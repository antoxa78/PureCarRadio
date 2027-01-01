package com.toxa.pureradio.dlna

import com.sun.net.httpserver.HttpServer
import com.toxa.pureradio.data.model.Station
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DlnaClientTest {
    private val client = DlnaClient(null)
    private fun device(location: String, base: String, control: String) = client.parseDeviceDescription(
        """<root xmlns="urn:schemas-upnp-org:device-1-0">$base
            <device><friendlyName>Living Room</friendlyName><deviceList><device>
            <serviceList><service>
                <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                <controlURL>$control</controlURL>
            </service></serviceList></device></deviceList></device></root>""", location
    ).single()

    @Test fun controlUrlsRespectDescriptorFallbackAndAbsoluteUrls() {
        val location = "http://speaker/desc/root.xml"
        assertEquals("http://speaker/desc/control", device(location, "", "control").controlUrl)
        val base = "<URLBase>http://speaker:8080/api/</URLBase>"
        assertEquals("http://speaker:8080/control", device(location, base, "/control").controlUrl)
        val absolute = "https://speaker:8443/control"
        assertEquals(absolute, device(location, base, absolute).controlUrl)
    }

    @Test fun rendererReceivesAllCommandsAtAdvertisedBase() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val address = "http://127.0.0.1:${server.address.port}"
        val actions = mutableListOf<String>()
        server.createContext("/api/control") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            actions.add(exchange.requestHeaders.getFirst("SOAPACTION").substringAfter('#').trim('"'))
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.start()
        try {
            val target = device("$address/desc/root.xml", "<URLBase>$address/api/</URLBase>", "control")
            val station = Station("id", "Radio", "https://example.org/live", "", "", "", null, "", 0, "", 128)
            runBlocking {
                client.setAvTransportUri(target, station).getOrThrow()
                client.play(target).getOrThrow()
                client.pause(target).getOrThrow()
                client.stop(target).getOrThrow()
            }
            assertEquals(listOf("SetAVTransportURI", "Play", "Pause", "Stop"), actions)
        } finally {
            server.stop(0)
        }
    }
}
