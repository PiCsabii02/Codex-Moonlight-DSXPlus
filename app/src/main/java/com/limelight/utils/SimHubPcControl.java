package com.limelight.utils;

import com.limelight.nvstream.http.ComputerDetails;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Local SimHub host control. A one-use host challenge binds each command to the bridge process. */
public final class SimHubPcControl {
    public static final String KEY_PREFERENCE = "simhub_pc_control_key";
    private static final int PORT = 6970;
    private static final int MAX_PACKET_SIZE = 512;
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Command {
        START_SUNSHINE("sunshine"), RESTART("restart");

        private final String wireName;

        Command(String wireName) {
            this.wireName = wireName;
        }
    }

    private SimHubPcControl() {}

    public static boolean isValidKey(String key) {
        return key != null && key.matches("[0-9a-fA-F]{32}");
    }

    public static boolean request(ComputerDetails pc, Command command, String key)
            throws IOException, GeneralSecurityException {
        Set<String> addresses = new LinkedHashSet<>();
        for (ComputerDetails.AddressTuple candidate : new ComputerDetails.AddressTuple[]{
                pc.localAddress, pc.manualAddress, pc.activeAddress}) {
            if (candidate != null) addresses.add(candidate.address);
        }

        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String nonce = hex(random);
        String operation = command.wireName + "|" + nonce;
        IOException lastError = new IOException("No reachable local PC address");
        for (String address : addresses) {
            boolean executed = false;
            try (DatagramSocket socket = new DatagramSocket()) {
                InetAddress host = InetAddress.getByName(address);
                if (!host.isSiteLocalAddress() && !host.isLinkLocalAddress()) continue;
                socket.connect(host, PORT);
                socket.setSoTimeout(1400);
                send(socket, "pc1|hello|" + operation);
                String prefix = "pc1|challenge|" + operation + "|";
                String challenge = receive(socket);
                if (!challenge.startsWith(prefix) || !challenge.substring(prefix.length()).matches("[0-9a-f]{32}")) {
                    throw new IOException("Invalid PC challenge");
                }

                String session = operation + "|" + challenge.substring(prefix.length());
                String execute = "pc1|execute|" + session;
                String authenticated = execute + "|" + sign(key, execute);
                socket.setSoTimeout(6000);
                executed = true;
                send(socket, authenticated);
                String result = receive(socket);
                String accepted = "pc1|result|" + session + "|accepted";
                String rejected = "pc1|result|" + session + "|rejected";
                if (matches(result, accepted + "|" + sign(key, accepted))) return true;
                if (matches(result, rejected + "|" + sign(key, rejected))) return false;
                throw new IOException("Invalid PC response");
            } catch (IOException e) {
                // Retry another address only before a privileged command was sent.
                if (executed) throw e;
                lastError = e;
            }
        }
        throw lastError;
    }

    private static void send(DatagramSocket socket, String data) throws IOException {
        byte[] bytes = data.getBytes(StandardCharsets.US_ASCII);
        socket.send(new DatagramPacket(bytes, bytes.length));
    }

    private static String receive(DatagramSocket socket) throws IOException {
        byte[] data = new byte[MAX_PACKET_SIZE];
        DatagramPacket packet = new DatagramPacket(data, data.length);
        socket.receive(packet);
        return new String(data, 0, packet.getLength(), StandardCharsets.US_ASCII);
    }

    private static String sign(String key, String payload) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII), "HmacSHA256"));
        return hex(mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII)));
    }

    private static boolean matches(String received, String expected) {
        return MessageDigest.isEqual(received.getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII));
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value & 0xFF) >>> 4, 16));
            builder.append(Character.forDigit(value & 0x0F, 16));
        }
        return builder.toString();
    }
}
