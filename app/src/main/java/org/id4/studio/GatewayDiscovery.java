// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** One HSFZ identification request, never a diagnostic login or automatic follow-up.
 * Only for a caller-confirmed isolated ENET /16 or cable /24 link. Returns an untrusted suggestion.
 * Protocol references: klartext docs/protocol-reference.md §2.5 and diagwire HSFZ.
 */
final class GatewayDiscovery {
    private static final int PORT = 6811;
    private static final int LENGTH = 56;
    private static final byte[] ADDRESS_MARKER = "DIAGADR10BMWMAC".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] VEHICLE_MARKER = "BMWVIN".getBytes(StandardCharsets.US_ASCII);

    interface Link {
        void send(DatagramPacket request) throws IOException;
        void receive(DatagramPacket reply, int timeoutMs) throws IOException;
    }

    private interface SourceCheck {
        void verify(Inet4Address sender) throws IOException;
    }

    private static boolean matches(byte[] data, int offset, byte[] marker) {
        for (int i = 0; i < marker.length; i++) {
            if (data[offset + i] != marker[i]) return false;
        }
        return true;
    }

    private static Inet4Address source(DatagramPacket packet, InetAddress local) throws IOException {
        byte[] data = packet.getData();
        InetAddress sender = packet.getAddress();
        if (packet.getOffset() != 0 || packet.getLength() != LENGTH || packet.getPort() != PORT ||
            !(sender instanceof Inet4Address) || sender.equals(local) ||
            data[0] != 0 || data[1] != 0 || data[2] != 0 || data[3] != 50 ||
            data[4] != 0 || data[5] != 0x11 || !matches(data, 6, ADDRESS_MARKER) ||
            !matches(data, 33, VEHICLE_MARKER)) throw new IOException();

        // Neither the MAC nor the VIN is decoded, compared, logged, saved or forwarded.
        return (Inet4Address)sender;
    }

    static String discover(InetAddress local, Link link) throws IOException {
        if (!(local instanceof Inet4Address)) throw new IOException();
        EnetIdentity.gateway(local.getHostAddress());
        InetAddress broadcast = InetAddress.getByAddress(new byte[]{(byte)169, (byte)254, -1, -1});
        return exchange(local, broadcast, link, sender -> EnetIdentity.gateway(sender.getHostAddress()))
            .getHostAddress();
    }

    static Inet4Address discoverCable(Inet4Address local, Inet4Address broadcast, Link link)
        throws IOException {
        if (local == null || broadcast == null || !isCableHost(local)) throw new IOException();
        byte[] subnet = local.getAddress();
        byte[] destination = broadcast.getAddress();
        if (!sameSubnet(subnet, destination) || destination[3] != (byte)255) throw new IOException();
        return exchange(local, broadcast, link, sender -> {
            if (!sameSubnet(subnet, sender.getAddress()) || !isCableHost(sender)) throw new IOException();
        });
    }

    private static boolean sameSubnet(byte[] first, byte[] second) {
        return first[0] == second[0] && first[1] == second[1] && first[2] == second[2];
    }

    /** A usable host inside an RFC 1918 cable subnet with a fixed /24 prefix. */
    static boolean isCableHost(Inet4Address ip) {
        byte[] address = ip.getAddress();
        int first = address[0] & 255;
        int second = address[1] & 255;
        boolean privateNetwork = first == 10 || (first == 172 && second >= 16 && second <= 31) ||
            (first == 192 && second == 168);
        return privateNetwork && address[3] != 0 && address[3] != (byte)255;
    }

    private static Inet4Address exchange(InetAddress local, InetAddress broadcast, Link link,
        SourceCheck check) throws IOException {
        byte[] request = {0, 0, 0, 0, 0, 0x11};
        link.send(new DatagramPacket(request, request.length, broadcast, PORT));
        long deadline = System.nanoTime() + 1_600_000_000L;
        Inet4Address candidate = null;
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) break;
            // Extra byte detects an oversized response even if the socket truncates it.
            byte[] buffer = new byte[LENGTH + 1];
            try {
                DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
                link.receive(reply, (int) ((remaining + 999_999L) / 1_000_000L));
                if (candidate != null) throw new IOException();
                candidate = source(reply, local);
                check.verify(candidate);
            } catch (SocketTimeoutException done) {
                break;
            } finally {
                Arrays.fill(buffer, (byte)0);
            }
        }
        if (candidate == null) throw new IOException();
        return candidate;
    }
}
