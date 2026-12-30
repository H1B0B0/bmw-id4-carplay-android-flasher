package org.id4.studio;

import java.io.IOException;
import java.net.*;
import java.util.Arrays;
import static org.id4.studio.Checks.expect;
import static org.id4.studio.Checks.refused;

public final class GatewayChecks {
    private static byte[] example() {
        // Empty opaque fields rather than identifiers from any vehicle.
        byte[] response = new byte[56];
        response[3] = 50;
        response[5] = 17;
        System.arraycopy("DIAGADR10BMWMAC".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
            0, response, 6, 15);
        System.arraycopy("BMWVIN".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
            0, response, 33, 6);
        return response;
    }

    private static InetAddress ip(int last) throws IOException {
        return InetAddress.getByAddress(new byte[]{(byte)169, (byte)254, 2, (byte)last});
    }

    private static class FakeLink implements GatewayDiscovery.Link {
        byte[] message = example();
        int port = 6811;
        int sends, receives;
        InetAddress[] replies;
        byte[] lastBuffer;
        FakeLink(InetAddress... senders) { replies = senders; }

        public void send(DatagramPacket request) {
            sends++;
            expect(sends == 1 && request.getPort() == 6811);
            expect(request.getAddress().getHostAddress().equals("169.254.255.255"));
            expect(request.getLength() == 6 &&
                Arrays.equals(request.getData(), new byte[]{0,0,0,0,0,17}));
        }

        public void receive(DatagramPacket packet, int timeoutMs) throws IOException {
            expect(timeoutMs > 0 && timeoutMs <= 1600);
            if (lastBuffer != null) expect(Arrays.equals(lastBuffer, new byte[57]));
            if (receives == replies.length) throw new SocketTimeoutException();
            packet.setAddress(replies[receives++]);
            packet.setPort(port);
            lastBuffer = packet.getData();
            int size = Math.min(message.length, lastBuffer.length);
            System.arraycopy(message, 0, lastBuffer, 0, size);
            packet.setLength(size);
        }
    }

    public static void run() throws IOException {
        FakeLink valid = new FakeLink(ip(3));
        expect(GatewayDiscovery.discover(ip(2), valid).equals("169.254.2.3"));
        expect(valid.sends == 1 && valid.receives == 1);
        InetAddress external = InetAddress.getByAddress(new byte[]{(byte)192,0,2,1});
        FakeLink invalidLocal = new FakeLink(ip(3));
        refused(() -> GatewayDiscovery.discover(external, invalidLocal));
        expect(invalidLocal.sends == 0);

        FakeLink wrongPort = new FakeLink(ip(3));
        wrongPort.port = 6801;
        for (FakeLink link : new FakeLink[]{new FakeLink(), new FakeLink(ip(2)),
                new FakeLink(external), new FakeLink(ip(3),ip(3)), new FakeLink(ip(3),ip(4)),
                new FakeLink(InetAddress.getByAddress(new byte[]{(byte)169,(byte)254,(byte)199,99})),
                wrongPort}) {
            refused(() -> GatewayDiscovery.discover(ip(2), link));
            expect(link.sends == 1);
            if (link.lastBuffer != null) expect(Arrays.equals(link.lastBuffer, new byte[57]));
        }
        for (int position : new int[]{0,3,5,6,14,20,33,38}) {
            FakeLink broken = new FakeLink(ip(3));
            broken.message[position] ^= 1;
            refused(() -> GatewayDiscovery.discover(ip(2), broken));
            expect(Arrays.equals(broken.lastBuffer, new byte[57]));
        }
        for (int length : new int[]{0,6,55,57,80}) {
            FakeLink broken = new FakeLink(ip(3));
            broken.message = Arrays.copyOf(broken.message, length);
            refused(() -> GatewayDiscovery.discover(ip(2), broken));
        }
    }

    public static void main(String[] args) throws IOException {
        run();
        System.out.println("Synthetic HSFZ discovery checks passed: " + Checks.checks);
    }
}
