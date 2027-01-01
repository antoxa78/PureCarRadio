package com.toxa.pureradio.dlna

import android.net.wifi.WifiManager
import android.os.SystemClock
import com.toxa.pureradio.data.model.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.coroutines.coroutineContext

/** A UPnP/DLNA MediaRenderer (or any device exposing the AVTransport service). */
data class DlnaDevice(
    val id: String,
    val name: String,
    val manufacturer: String?,
    val modelName: String?,
    val location: String,
    val controlUrl: String,
    val serviceType: String
) {
    /** Secondary line shown under the device name in the picker. */
    val description: String?
        get() = listOfNotNull(manufacturer, modelName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
            .ifBlank { null }
}

/**
 * Minimal UPnP AVTransport client: SSDP discovery over multicast plus the
 * SetAVTransportURI / Play / Pause / Stop SOAP actions. No third-party
 * libraries are needed, which keeps the app APK small and offline-friendly.
 */
internal class DlnaClient(private val wifiManager: WifiManager?) : DlnaTransport {
    suspend fun discover(
        timeoutMs: Long = 5000L,
        onDevice: (DlnaDevice) -> Unit
    ): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val multicastLock = try {
            wifiManager?.createMulticastLock("PureRadioDlna")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }
        val socket = try {
            DatagramSocket().apply {
                broadcast = true
                soTimeout = 500
            }
        } catch (e: Exception) {
            multicastLock?.let { runCatching { it.release() } }
            throw e
        }

        try {
            val found = LinkedHashMap<String, DlnaDevice>()
            coroutineScope {
                val seenLocations = ConcurrentHashMap.newKeySet<String>()
                val targetAddress = InetAddress.getByName(SSDP_ADDRESS)
                val buffer = ByteArray(8192)
                val deadline = SystemClock.elapsedRealtime() + timeoutMs
                val targets = listOf(
                    "urn:schemas-upnp-org:device:MediaRenderer:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:2",
                    "urn:schemas-upnp-org:device:MediaRenderer:3",
                    "urn:schemas-upnp-org:service:AVTransport:1"
                )
                var nextSearchAt = 0L

                while (coroutineContext.isActive) {
                    val now = SystemClock.elapsedRealtime()
                    if (now >= deadline) break

                    if (now >= nextSearchAt) {
                        for (target in targets) {
                            val bytes = buildSearchRequest(target).toByteArray(Charsets.UTF_8)
                            try {
                                socket.send(DatagramPacket(bytes, bytes.size, targetAddress, SSDP_PORT))
                            } catch (_: Exception) {
                            }
                        }
                        nextSearchAt = now + 1500L
                    }

                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0) break
                    val untilNextSearch = (nextSearchAt - SystemClock.elapsedRealtime()).coerceAtLeast(50L)
                    socket.soTimeout = minOf(untilNextSearch, remaining).coerceAtMost(500L).toInt().coerceAtLeast(50)

                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val response = String(packet.data, packet.offset, packet.length, Charsets.ISO_8859_1)
                        val location = parseHeader(response, "LOCATION") ?: continue
                        if (!seenLocations.add(location)) continue
                        launch {
                            val devices = fetchDevices(location)
                            synchronized(found) {
                                devices.forEach { device ->
                                    if (!found.containsKey(device.id)) {
                                        found[device.id] = device
                                        runCatching { onDevice(device) }
                                    }
                                }
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
            found.values.toList()
        } finally {
            runCatching { socket.close() }
            multicastLock?.let { runCatching { it.release() } }
        }
    }

    override suspend fun setAvTransportUri(device: DlnaDevice, station: Station): Result<Unit> {
        val uri = escapeXml(station.streamUrl.trim())
        val metadata = escapeXml(buildDidlMetadata(station))
        return invokeAction(
            device = device,
            action = "SetAVTransportURI",
            arguments = "<InstanceID>0</InstanceID>" +
                "<CurrentURI>$uri</CurrentURI>" +
                "<CurrentURIMetaData>$metadata</CurrentURIMetaData>"
        )
    }

    override suspend fun play(device: DlnaDevice): Result<Unit> = invokeAction(
        device = device,
        action = "Play",
        arguments = "<InstanceID>0</InstanceID><Speed>1</Speed>"
    )

    override suspend fun pause(device: DlnaDevice): Result<Unit> = invokeAction(
        device = device,
        action = "Pause",
        arguments = "<InstanceID>0</InstanceID>"
    )

    override suspend fun stop(device: DlnaDevice): Result<Unit> = invokeAction(
        device = device,
        action = "Stop",
        arguments = "<InstanceID>0</InstanceID>"
    )

    private suspend fun invokeAction(
        device: DlnaDevice,
        action: String,
        arguments: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    <u:$action xmlns:u="${device.serviceType}">
                      $arguments
                    </u:$action>
                  </s:Body>
                </s:Envelope>
            """.trimIndent()

            val connection = URL(device.controlUrl).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = if (action == "Stop") 1500 else 5000
                connection.readTimeout = if (action == "Stop") 1500 else 8000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                connection.setRequestProperty("SOAPACTION", "\"${device.serviceType}#$action\"")
                connection.setRequestProperty("Connection", "close")
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val detail = parseErrorMessage(responseBody) ?: "HTTP $code"
                    throw DlnaException(detail)
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun buildSearchRequest(target: String): String = buildString {
        append("M-SEARCH * HTTP/1.1\r\n")
        append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
        append("MAN: \"ssdp:discover\"\r\n")
        append("MX: 2\r\n")
        append("ST: $target\r\n")
        append("USER-AGENT: Android/UPnP/1.0 PureCarRadio/1.0\r\n")
        append("\r\n")
    }

    private fun parseHeader(message: String, name: String): String? {
        for (line in message.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("HTTP/", ignoreCase = true)) continue
            val separator = trimmed.indexOf(':')
            if (separator <= 0) continue
            val headerName = trimmed.substring(0, separator).trim()
            if (!headerName.equals(name, ignoreCase = true)) continue
            return trimmed.substring(separator + 1).trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    private fun fetchDevices(location: String): List<DlnaDevice> {
        val connection = try {
            URL(location).openConnection() as? HttpURLConnection
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return try {
            connection.connectTimeout = 2500
            connection.readTimeout = 3000
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Connection", "close")
            val code = connection.responseCode
            if (code !in 200..299) return emptyList()
            val xml = connection.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val copy = ByteArray(8192)
                var read: Int
                var total = 0
                while (stream.read(copy).also { read = it } >= 0) {
                    total += read
                    if (total > MAX_DESCRIPTION_BYTES) break
                    out.write(copy, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
            parseDeviceDescription(xml, connection.url.toString())
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    internal fun parseDeviceDescription(xml: String, location: String): List<DlnaDevice> {
        val document = try {
            val factory = DocumentBuilderFactory.newInstance()
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            factory.isExpandEntityReferences = false
            val builder = factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            builder.parse(InputSource(StringReader(xml)))
        } catch (_: Exception) {
            return emptyList()
        }

        val root = document.documentElement ?: return emptyList()
        val results = mutableListOf<DlnaDevice>()
        val rootDevice = directChild(root, "device") ?: root
        val base = childText(root, "URLBase")?.let { resolveUrl(location, it) } ?: location
        visitDevice(rootDevice, null, location, base, results)
        return results
    }

    private fun visitDevice(
        deviceElement: Element,
        inheritedFriendlyName: String?,
        location: String,
        base: String,
        out: MutableList<DlnaDevice>
    ) {
        val friendlyName = childText(deviceElement, "friendlyName") ?: inheritedFriendlyName
        val manufacturer = childText(deviceElement, "manufacturer")
        val modelName = childText(deviceElement, "modelName")
        val udn = childText(deviceElement, "UDN")

        directChild(deviceElement, "serviceList")?.let { serviceList ->
            directChildren(serviceList, "service").forEach { service ->
                val serviceType = childText(service, "serviceType") ?: return@forEach
                if (!serviceType.contains(":service:AVTransport:", ignoreCase = true)) return@forEach
                val controlUrl = childText(service, "controlURL") ?: return@forEach
                val resolvedControlUrl = resolveUrl(base, controlUrl) ?: return@forEach
                val id = udn ?: "$location|$resolvedControlUrl"
                if (out.any { it.id == id }) return@forEach
                val name = friendlyName?.takeIf { it.isNotBlank() }
                    ?: modelName?.takeIf { it.isNotBlank() }
                    ?: runCatching { URL(location).host }.getOrNull()
                    ?: "DLNA device"
                out.add(
                    DlnaDevice(
                        id = id,
                        name = name,
                        manufacturer = manufacturer,
                        modelName = modelName,
                        location = location,
                        controlUrl = resolvedControlUrl,
                        serviceType = serviceType.trim()
                    )
                )
            }
        }

        directChild(deviceElement, "deviceList")?.let { deviceList ->
            directChildren(deviceList, "device").forEach { embedded ->
                visitDevice(embedded, friendlyName, location, base, out)
            }
        }
    }

    private fun directChild(element: Element, name: String): Element? = directChildren(element, name).firstOrNull()

    private fun directChildren(element: Element, name: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && localName(node) == name) {
                result.add(node as Element)
            }
        }
        return result
    }

    private fun childText(element: Element, name: String): String? =
        directChild(element, name)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun localName(node: Node): String {
        val name = node.localName ?: node.nodeName.orEmpty()
        return name.substringAfter(':')
    }

    private fun resolveUrl(base: String, relative: String): String? = try {
        URL(URL(base), relative.trim()).takeIf {
            it.protocol in setOf("http", "https") && it.host.isNotBlank()
        }?.toString()
    } catch (_: Exception) {
        null
    }

    private fun parseErrorMessage(body: String): String? {
        val description = Regex(
            "<(?:[\\w-]+:)?errorDescription[^>]*>([^<]*)<",
            RegexOption.DOT_MATCHES_ALL
        ).find(body)?.groupValues?.getOrNull(1)?.trim()
        val code = Regex(
            "<(?:[\\w-]+:)?errorCode[^>]*>([^<]*)<",
            RegexOption.DOT_MATCHES_ALL
        ).find(body)?.groupValues?.getOrNull(1)?.trim()
        return when {
            !description.isNullOrEmpty() && !code.isNullOrEmpty() -> "$description (UPnP $code)"
            !description.isNullOrEmpty() -> description
            !code.isNullOrEmpty() -> "UPnP error $code"
            else -> null
        }
    }

    fun buildDidlMetadata(station: Station): String {
        val title = escapeXml(station.name.ifBlank { "Radio" })
        val creator = escapeXml(
            station.tags.ifBlank { station.language }.ifBlank { station.country }
        )
        val artwork = station.favicon.trim()
            .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            ?.takeIf { !it.lowercase().endsWith(".ico") }
            ?.let { escapeXml(it) }
        val id = escapeXml(station.stationUuid.ifBlank { "station" })
        return buildString {
            append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" ")
            append("xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            append("xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
            append("<item id=\"$id\" parentID=\"-1\" restricted=\"1\">")
            append("<dc:title>$title</dc:title>")
            if (creator.isNotEmpty()) append("<dc:creator>$creator</dc:creator>")
            append("<upnp:class>object.item.audioItem.audioBroadcast</upnp:class>")
            if (artwork != null) append("<upnp:albumArtURI>$artwork</upnp:albumArtURI>")
            append("</item></DIDL-Lite>")
        }
    }

    private fun escapeXml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch == '\n' || ch == '\r' || ch == '\t' || ch >= ' ') append(ch)
            }
        }
    }

    private class DlnaException(message: String) : Exception(message)

    companion object {
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val MAX_DESCRIPTION_BYTES = 512 * 1024
    }
}
