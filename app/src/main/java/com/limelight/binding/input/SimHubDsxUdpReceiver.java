package com.limelight.binding.input;

import android.util.Log;

import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/** Receives authenticated SimHub DSX bridge state on the local network. */
public final class SimHubDsxUdpReceiver implements AutoCloseable {
    private static final String TAG = "SimHubDsxBridge";
    public static final int DEFAULT_PORT = 6968;

    private final String key;
    private final DualSenseBluetoothOutput output;
    private volatile boolean closed;
    private DatagramSocket socket;
    private Thread worker;
    private int lastSequence = -1;

    public SimHubDsxUdpReceiver(String key, DualSenseBluetoothOutput output) {
        this.key = key;
        this.output = output;
    }

    public synchronized void start() {
        if (closed || worker != null || key == null || key.length() < 8) return;
        worker = new Thread(this::receiveLoop, "Moonlight-SimHub-DSX");
        worker.setDaemon(true);
        worker.start();
    }

    private void receiveLoop() {
        try (DatagramSocket receiver = new DatagramSocket(null)) {
            receiver.setReuseAddress(true);
            receiver.bind(new InetSocketAddress(DEFAULT_PORT));
            synchronized (this) { socket = receiver; }
            byte[] buffer = new byte[4096];
            while (!closed) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                receiver.receive(packet);
                try {
                    JSONObject state = new JSONObject(new String(packet.getData(), packet.getOffset(),
                            packet.getLength(), StandardCharsets.UTF_8));
                    if (!"simhub-dsx-state".equals(state.optString("type")) ||
                            state.optInt("version", 0) != 1 || !key.equals(state.optString("token"))) continue;
                    int sequence = state.optInt("seq", -1);
                    if (sequence < 0 || (lastSequence >= 0 && sequence <= lastSequence)) continue;
                    lastSequence = sequence;
                    output.setRemoteState(state);
                } catch (Exception ex) {
                    Log.w(TAG, "Ignoring malformed SimHub bridge datagram", ex);
                }
            }
        } catch (Exception ex) {
            if (!closed) Log.e(TAG, "Could not receive SimHub bridge packets on UDP/" + DEFAULT_PORT, ex);
        } finally {
            output.clearRemoteState();
            synchronized (this) { socket = null; }
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (socket != null) socket.close();
        if (worker != null) worker.interrupt();
        output.clearRemoteState();
    }
}
