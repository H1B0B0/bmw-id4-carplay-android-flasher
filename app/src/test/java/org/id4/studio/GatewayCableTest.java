// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import org.junit.Test;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class GatewayCableTest {
    private static final int PORT = 6811;
    private static final Inet4Address LOCAL = ipv4(192, 168, 42, 3);
    private static final Inet4Address BROADCAST = ipv4(192, 168, 42, 255);
    private static final Inet4Address PEER = ipv4(192, 168, 42, 7);

    @Test
    public void oneCableRequestReturnsOnePeerAndClearsBuffers() throws IOException {
        Fixture link = new Fixture(BROADCAST, response(PEER));
        assertEquals(PEER, GatewayDiscovery.discoverCable(LOCAL, BROADCAST, link));
        assertEquals(1, link.sends);
        assertEquals(2, link.buffers.size());
        for (byte[] buffer : link.buffers) assertArrayEquals(new byte[buffer.length], buffer);
    }

    @Test
    public void additionalPrivateRangesStillUseOneExactSubnetBroadcast() throws IOException {
        for (int[] prefix : new int[][]{{10, 4}, {172, 16}, {172, 31}}) {
            int first = prefix[0], second = prefix[1];
            Inet4Address local = ipv4(first, second, 42, 3);
            Inet4Address broadcast = ipv4(first, second, 42, 255);
            Inet4Address peer = ipv4(first, second, 42, 7);
            Fixture valid = new Fixture(broadcast, response(peer));
            assertEquals(peer, GatewayDiscovery.discoverCable(local, broadcast, valid));
            assertEquals(1, valid.sends);

            Fixture invalidBroadcast = new Fixture(broadcast);
            assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(
                local, ipv4(first, second, 43, 255), invalidBroadcast));
            assertEquals(0, invalidBroadcast.sends);

            for (InetAddress rejected : new InetAddress[]{
                ipv4(first, second, 43, 7), ipv4(first, second, 42, 0), broadcast, local, PEER
            }) {
                Fixture invalid = new Fixture(broadcast, response(rejected));
                assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(local, broadcast, invalid));
                assertEquals(1, invalid.sends);
            }
        }
    }

    @Test
    public void nonPrivateSubnetsAndReservedHostOctetsDoNotSend() {
        for (int[] prefix : new int[][]{
            {172, 15}, {172, 32}, {192, 169}, {100, 64}, {198, 51}, {224, 1}, {127, 0}
        }) {
            Inet4Address local = ipv4(prefix[0], prefix[1], 42, 3);
            Inet4Address broadcast = ipv4(prefix[0], prefix[1], 42, 255);
            Fixture link = new Fixture(broadcast);
            assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(local, broadcast, link));
            assertEquals(0, link.sends);
        }
        for (int host : new int[]{0, 255}) {
            Inet4Address local = ipv4(10, 4, 42, host);
            Inet4Address broadcast = ipv4(10, 4, 42, 255);
            Fixture link = new Fixture(broadcast);
            assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(local, broadcast, link));
            assertEquals(0, link.sends);
        }
    }

    @Test
    public void invalidCableAddressingDoesNotSend() {
        Fixture link = new Fixture(BROADCAST);
        for (Inet4Address local : new Inet4Address[]{
            null, ipv4(169, 254, 42, 3), ipv4(192, 168, 42, 0), BROADCAST
        }) {
            assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(local, BROADCAST, link));
        }
        for (Inet4Address broadcast : new Inet4Address[]{
            null, ipv4(192, 168, 43, 255), ipv4(192, 168, 42, 254), ipv4(255, 255, 255, 255)
        }) {
            assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(LOCAL, broadcast, link));
        }
        assertEquals(0, link.sends);
        assertTrue(link.buffers.isEmpty());
    }

    @Test
    public void invalidCablePeersAreRefused() {
        for (InetAddress peer : new InetAddress[]{
            LOCAL, BROADCAST, ipv4(192, 168, 42, 0), ipv4(192, 168, 43, 7),
            ipv4(169, 254, 42, 7), InetAddress.getLoopbackAddress()
        }) {
            refuse(response(peer));
        }
    }

    @Test
    public void missingMalformedAndAmbiguousRepliesAreRefused() {
        DatagramPacket oversized = new DatagramPacket(new byte[57], 57, PEER, PORT);
        System.arraycopy(response(PEER).getData(), 0, oversized.getData(), 0, 56);
        DatagramPacket wrongPort = response(PEER);
        wrongPort.setPort(PORT + 1);
        DatagramPacket wrongMarker = response(PEER);
        wrongMarker.getData()[33] = 0;
        refuse();
        refuse(oversized);
        refuse(wrongPort);
        refuse(wrongMarker);
        refuse(response(PEER), response(ipv4(192, 168, 42, 8)));
        refuse(response(PEER), response(PEER));
    }

    @Test
    public void originalLinkLocalDiscoveryRetainsItsAddressRules() throws IOException {
        Inet4Address local = ipv4(169, 254, 42, 3);
        Inet4Address broadcast = ipv4(169, 254, 255, 255);
        Inet4Address peer = ipv4(169, 254, 43, 255);
        Fixture link = new Fixture(broadcast, response(peer));
        assertEquals("169.254.43.255", GatewayDiscovery.discover(local, link));
        assertEquals(1, link.sends);
        assertThrows(IOException.class, () -> GatewayDiscovery.discover(local,
            new Fixture(broadcast, response(PEER))));
        assertThrows(IOException.class, () -> GatewayDiscovery.discover(local,
            new Fixture(broadcast, response(peer), response(peer))));
    }

    private static void refuse(DatagramPacket... packets) {
        Fixture link = new Fixture(BROADCAST, packets);
        assertThrows(IOException.class, () -> GatewayDiscovery.discoverCable(LOCAL, BROADCAST, link));
        assertEquals(1, link.sends);
        for (byte[] buffer : link.buffers) assertArrayEquals(new byte[buffer.length], buffer);
    }

    private static Inet4Address ipv4(int a, int b, int c, int d) {
        try {
            return (Inet4Address)InetAddress.getByAddress(new byte[]{(byte)a, (byte)b, (byte)c, (byte)d});
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static DatagramPacket response(InetAddress peer) {
        byte[] frame = new byte[56];
        frame[3] = 50;
        frame[5] = 0x11;
        byte[] addressMarker = "DIAGADR10BMWMAC".getBytes(StandardCharsets.US_ASCII);
        byte[] vehicleMarker = "BMWVIN".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(addressMarker, 0, frame, 6, addressMarker.length);
        System.arraycopy(vehicleMarker, 0, frame, 33, vehicleMarker.length);
        return new DatagramPacket(frame, frame.length, peer, PORT);
    }

    private static final class Fixture implements GatewayDiscovery.Link {
        private final Inet4Address broadcast;
        private final DatagramPacket[] packets;
        private final List<byte[]> buffers = new ArrayList<>();
        private int sends;
        private int received;
        private int previousTimeoutMs = 1600;

        Fixture(Inet4Address broadcast, DatagramPacket... packets) {
            this.broadcast = broadcast;
            this.packets = packets;
        }

        @Override public void send(DatagramPacket request) {
            sends++;
            assertEquals(broadcast, request.getAddress());
            assertEquals(PORT, request.getPort());
            assertEquals(6, request.getLength());
            assertArrayEquals(new byte[]{0, 0, 0, 0, 0, 0x11}, request.getData());
        }

        @Override public void receive(DatagramPacket reply, int timeoutMs) throws IOException {
            assertEquals(1, sends);
            assertTrue(timeoutMs > 0 && timeoutMs <= previousTimeoutMs);
            previousTimeoutMs = timeoutMs;
            buffers.add(reply.getData());
            if (received == packets.length) throw new SocketTimeoutException();
            DatagramPacket packet = packets[received++];
            int length = Math.min(packet.getLength(), reply.getLength());
            System.arraycopy(packet.getData(), packet.getOffset(), reply.getData(), 0, length);
            reply.setLength(length);
            reply.setAddress(packet.getAddress());
            reply.setPort(packet.getPort());
        }
    }
}
