package com.hello.chatapp.support;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A ClamAV daemon for tests: it reads files sent with {@code INSTREAM} and gives the configured reply.
 */
public final class FakeClamd implements AutoCloseable {

    public static final String CLEAN = "stream: OK";
    public static final String INFECTED = "stream: Test-Malware FOUND";

    private final ServerSocket server;
    private final List<byte[]> scannedFiles = new CopyOnWriteArrayList<>();
    private volatile String reply = CLEAN;
    private volatile Runnable duringScan = () -> { };

    /**
     * Starts the daemon on a free loopback port. Its thread ends with the test JVM.
     */
    public FakeClamd() {
        try {
            server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Thread.ofVirtual().start(this::acceptConnections);
    }

    public int port() {
        return server.getLocalPort();
    }

    /**
     * Sets the reply to every following scan; {@code null} means the daemon never answers.
     */
    public void replyWith(String nextReply) {
        this.reply = nextReply;
    }

    /**
     * Runs {@code action} each time a file has arrived, before the reply.
     */
    public void duringScan(Runnable action) {
        this.duringScan = action;
    }

    /**
     * Returns the content of every file received so far.
     */
    public List<byte[]> scannedFiles() {
        return scannedFiles;
    }

    /**
     * Goes back to clean replies and forgets the received files.
     */
    public void reset() {
        reply = CLEAN;
        duringScan = () -> { };
        scannedFiles.clear();
    }

    @Override
    public void close() throws IOException {
        server.close();
    }

    private void acceptConnections() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                Thread.ofVirtual().start(() -> answer(socket));
            } catch (IOException e) {
                return;
            }
        }
    }

    /**
     * Reads one command and its chunks, then replies as clamd does.
     */
    private void answer(Socket socket) {
        try (socket) {
            DataInputStream input = new DataInputStream(socket.getInputStream());
            String command = new String(input.readNBytes(10), StandardCharsets.US_ASCII);
            if (!"zINSTREAM\0".equals(command)) {
                return;
            }
            ByteArrayOutputStream file = new ByteArrayOutputStream();
            for (int length = input.readInt(); length > 0; length = input.readInt()) {
                file.write(input.readNBytes(length));
            }
            scannedFiles.add(file.toByteArray());
            duringScan.run();
            if (reply == null) {
                // Hold the connection until the client gives up.
                input.read();
                return;
            }
            socket.getOutputStream().write((reply + "\0").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // The client closed the connection.
        }
    }
}
