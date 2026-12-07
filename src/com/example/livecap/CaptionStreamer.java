package com.example.livecap;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.OutputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Two tiny local servers, both plain text so a Windows laptop needs no app:
 *   TCP  8765 : newline-delimited JSON events (PowerShell / netcat / any client)
 *   HTTP 8766 : GET / -> live web page, GET /events -> Server-Sent Events stream
 */
public final class CaptionStreamer {
    private static final String TAG = "LiveCap";
    public static final int TCP_PORT = 8765;
    public static final int HTTP_PORT = 8766;

    private static CaptionStreamer INSTANCE;

    public static synchronized CaptionStreamer getInstance(Context c) {
        if (INSTANCE == null) INSTANCE = new CaptionStreamer(c.getApplicationContext());
        return INSTANCE;
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final Context app;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final CopyOnWriteArrayList<Client> clients = new CopyOnWriteArrayList<Client>();
    private volatile boolean running;
    private ServerSocket tcp;
    private ServerSocket http;

    private CaptionStreamer(Context c) { this.app = c; }

    public synchronized void start() {
        if (running) return;
        running = true;
        pool.execute(new Runnable() { public void run() { acceptTcp(); } });
        pool.execute(new Runnable() { public void run() { acceptHttp(); } });
    }

    public synchronized void stop() {
        running = false;
        closeQuietly(tcp);
        closeQuietly(http);
        for (Client c : clients) c.close();
        clients.clear();
    }

    public void broadcast(String json) {
        if (!running || json == null) return;
        for (Client c : clients) c.offer(json);
    }

    public int clientCount() { return clients.size(); }

    private ServerSocket bind(int port) throws Exception {
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(port));
        return s;
    }

    private void acceptTcp() {
        try {
            tcp = bind(TCP_PORT);
            while (running) {
                final Socket s = tcp.accept();
                final Client c = new Client(s, false);
                clients.add(c);
                pool.execute(new Runnable() { public void run() { writeLoop(c); } });
                pool.execute(new Runnable() { public void run() { readTcp(c); } });
            }
        } catch (Throwable t) {
            Log.w(TAG, "TCP server stopped: " + t);
        }
    }

    private void readTcp(Client c) {
        try {
            c.offerRaw("{\"kind\":\"hello\",\"text\":\"LiveCap stream connected\",\"final\":true}");
            for (String replay : CaptionStore.getInstance(app).tail(50)) c.offerRaw(replay);
            BufferedReader r = new BufferedReader(new InputStreamReader(c.socket.getInputStream(), UTF8));
            String line;
            while (!c.closed && (line = r.readLine()) != null) {
                if ("HELLO".equalsIgnoreCase(line.trim())) {
                    c.offerRaw("{\"kind\":\"hello\",\"text\":\"LiveCap stream connected\",\"final\":true}");
                }
            }
        } catch (Throwable ignored) {
        } finally { c.close(); clients.remove(c); }
    }

    private void acceptHttp() {
        try {
            http = bind(HTTP_PORT);
            while (running) {
                final Socket s = http.accept();
                pool.execute(new Runnable() { public void run() { serveHttp(s); } });
            }
        } catch (Throwable t) {
            Log.w(TAG, "HTTP server stopped: " + t);
        }
    }

    private void serveHttp(Socket s) {
        Client sse = null;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8));
            String request = r.readLine();
            if (request == null) return;
            String line;
            while ((line = r.readLine()) != null && line.length() > 0) { /* drain headers */ }

            OutputStream out = s.getOutputStream();
            if (request.startsWith("GET /events")) {
                out.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: text/event-stream; charset=utf-8\r\n"
                        + "Cache-Control: no-cache\r\n"
                        + "Connection: keep-alive\r\n"
                        + "Access-Control-Allow-Origin: *\r\n"
                        + "\r\n").getBytes(UTF8));
                out.flush();
                sse = new Client(s, true);
                clients.add(sse);
                for (String replay : CaptionStore.getInstance(app).tail(50)) sse.offerRaw("data: " + replay + "\n\n");
                writeLoop(sse);
            } else {
                byte[] body = PAGE.getBytes(UTF8);
                out.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: text/html; charset=utf-8\r\n"
                        + "Content-Length: " + body.length + "\r\n"
                        + "Connection: close\r\n"
                        + "\r\n").getBytes(UTF8));
                out.write(body);
                out.flush();
            }
        } catch (Throwable ignored) {
        } finally {
            if (sse != null) { sse.close(); clients.remove(sse); }
            closeQuietly(s);
        }
    }

    private void writeLoop(Client c) {
        long last = System.currentTimeMillis();
        try {
            while (!c.closed) {
                String msg = c.queue.poll(1000, TimeUnit.MILLISECONDS);
                if (msg == null) {
                    if (c.sse && System.currentTimeMillis() - last > 15000) {
                        c.out.write(": keep-alive\n\n".getBytes(UTF8));
                        c.out.flush();
                        last = System.currentTimeMillis();
                    }
                    continue;
                }
                c.out.write((c.sse ? msg : msg + "\n").getBytes(UTF8));
                c.out.flush();
                last = System.currentTimeMillis();
            }
        } catch (Throwable ignored) {
        } finally { c.close(); clients.remove(c); }
    }

    private static void closeQuietly(Socket s) { try { if (s != null) s.close(); } catch (Throwable ignored) {} }
    private static void closeQuietly(ServerSocket s) { try { if (s != null) s.close(); } catch (Throwable ignored) {} }

    private static final class Client {
        final Socket socket;
        final OutputStream out;
        final boolean sse;
        final BlockingQueue<String> queue = new ArrayBlockingQueue<String>(256);
        volatile boolean closed;

        Client(Socket socket, boolean sse) throws Exception {
            this.socket = socket;
            this.sse = sse;
            this.out = socket.getOutputStream();
        }

        void offer(String json) { offerRaw(sse ? "data: " + json + "\n\n" : json); }
        void offerRaw(String s) { if (!closed) queue.offer(s); }
        void close() {
            closed = true;
            try { socket.close(); } catch (Throwable ignored) {}
        }
    }

    private static final String PAGE = "<!doctype html><html><head><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<title>LiveCap</title><style>"
            + "body{font:15px/1.5 system-ui,sans-serif;background:#0d1117;color:#e6edf3;margin:0;padding:16px}"
            + "h1{font-size:20px;color:#79c0ff}#log{white-space:pre-wrap;font-size:22px;"
            + "background:#161b22;border-radius:8px;padding:16px;min-height:60vh;margin-top:12px}"
            + ".dot{display:inline-block;width:9px;height:9px;border-radius:50%;background:#3fb950;margin-left:8px}"
            + "</style></head><body><h1>LiveCap live captions<span class='dot' id='dot'></span></h1>"
            + "<div id='log'>Waiting for captions...</div><script>"
            + "var log=document.getElementById('log'),dot=document.getElementById('dot'),seen=false;"
            + "function add(t){if(!seen){log.textContent='';seen=true;} log.textContent += t + '\\n';"
            + "window.scrollTo(0,document.body.scrollHeight);}"
            + "try{var es=new EventSource('/events');"
            + "es.onmessage=function(e){try{var o=JSON.parse(e.data);"
            + "if(o.kind==='final'||o.kind==='test'||o.kind==='partial') add((o.final?'':'> ') + o.text);"
            + "}catch(err){}};es.onerror=function(){dot.style.background='#f85149';};"
            + "}catch(e){log.textContent='SSE unsupported';}</script></body></html>";
}
