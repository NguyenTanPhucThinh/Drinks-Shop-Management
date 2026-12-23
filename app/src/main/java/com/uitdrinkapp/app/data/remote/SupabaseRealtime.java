package com.uitdrinkapp.app.data.remote;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Supabase Realtime (Postgres Changes) over one WebSocket, protocol 1.0.0:
 * https://supabase.com/docs/guides/realtime/protocol
 *
 * Runs onChange after any change the signed-in account may see in the given tables (RLS still applies),
 * and once each time the subscription starts, so changes missed while disconnected are loaded too.
 * onChange runs on a background thread, never two at once; a burst of changes runs it once more.
 */
public final class SupabaseRealtime {
    private static final long HEARTBEAT_SECONDS = 25; // the server closes the socket without one
    private static final long RETRY_SECONDS = 5;
    private static final String TOPIC = "realtime:app";

    private final SupabaseClient client;
    private final String[] tables;
    private final Runnable onChange;
    private final OkHttpClient http = new OkHttpClient();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final AtomicBoolean changePending = new AtomicBoolean();

    private boolean running;
    private WebSocket socket;
    private ScheduledFuture<?> heartbeat;
    private String token = "";
    private int ref;
    private volatile boolean reloaded; // since start(): at least one reload was tried

    public SupabaseRealtime(SupabaseClient client, Runnable onChange, String... tables) {
        this.client = client;
        this.onChange = onChange;
        this.tables = tables;
    }

    /** Connects, or reconnects as the account now signed in. */
    public synchronized void start() {
        running = true;
        reloaded = false;
        disconnect();
        worker.execute(this::connect);
    }

    public synchronized void stop() {
        running = false;
        disconnect();
    }

    private synchronized void connect() {
        if (!running || socket != null) return;
        String address = client.url.replaceFirst("^http", "ws") + "/realtime/v1/websocket?vsn=1.0.0&apikey="
                + android.net.Uri.encode(client.key);
        socket = http.newWebSocket(new Request.Builder().url(address).build(), new Listener());
    }

    private synchronized void disconnect() {
        if (heartbeat != null) heartbeat.cancel(false);
        heartbeat = null;
        if (socket != null) socket.cancel();
        socket = null;
    }

    /** The socket failed or the server closed the channel: start again a little later. */
    private synchronized void retry(WebSocket failed) {
        if (failed != socket) return; // an old socket, already replaced
        disconnect();
        // No network from the start: reload once anyway, so screens stop showing the skeleton.
        if (running && !reloaded) changed();
        if (running) worker.schedule(this::connect, RETRY_SECONDS, TimeUnit.SECONDS);
    }

    private synchronized void send(WebSocket target, String event, String topic, JSONObject payload) {
        if (target != socket) return;
        try {
            target.send(new JSONObject().put("topic", topic).put("event", event).put("payload", payload)
                    .put("ref", String.valueOf(++ref)).put("join_ref", "1").toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Signed out: stops for good. No network: the socket fails too and retry() takes over. */
    private String freshToken(WebSocket target) {
        try {
            return client.accessToken();
        } catch (SupabaseClient.Failure failure) {
            if (failure.status == 401) stop(); else retry(target);
            return null;
        }
    }

    private void join(WebSocket target) {
        String fresh = freshToken(target);
        if (fresh == null) return;
        token = fresh;
        try {
            JSONArray changes = new JSONArray();
            for (String table : tables)
                changes.put(new JSONObject().put("event", "*").put("schema", "public").put("table", table));
            JSONObject config = new JSONObject().put("postgres_changes", changes).put("private", false)
                    .put("broadcast", new JSONObject().put("self", false))
                    .put("presence", new JSONObject().put("enabled", false));
            send(target, "phx_join", TOPIC, new JSONObject().put("config", config).put("access_token", token));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        synchronized (this) {
            if (target == socket) heartbeat = worker.scheduleWithFixedDelay(() -> beat(target),
                    HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** Keeps the socket open and hands Realtime the token whenever SupabaseClient has refreshed it. */
    private void beat(WebSocket target) {
        send(target, "heartbeat", "phoenix", new JSONObject());
        String fresh = freshToken(target);
        if (fresh == null || fresh.equals(token)) return;
        token = fresh;
        try {
            send(target, "access_token", TOPIC, new JSONObject().put("access_token", token));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void changed() {
        reloaded = true;
        if (!changePending.compareAndSet(false, true)) return;
        worker.execute(() -> {
            changePending.set(false);
            try {
                onChange.run();
            } catch (RuntimeException ignored) {
                // shortcut: a reload that fails (no network) waits for the next change or reconnect.
            }
        });
    }

    private final class Listener extends WebSocketListener {
        @Override public void onOpen(WebSocket webSocket, Response response) {
            worker.execute(() -> join(webSocket)); // the token may need the network
        }

        @Override public void onMessage(WebSocket webSocket, String text) {
            JSONObject message;
            try {
                message = new JSONObject(text);
            } catch (JSONException e) {
                return;
            }
            JSONObject payload = message.optJSONObject("payload");
            if (payload == null) payload = new JSONObject();
            switch (message.optString("event")) {
                case "postgres_changes":
                    changed();
                    break;
                case "system": // "Subscribed to PostgreSQL": catch up on what changed while away
                    if ("postgres_changes".equals(payload.optString("extension"))
                            && "ok".equals(payload.optString("status"))) changed();
                    break;
                case "phx_reply":
                    if (TOPIC.equals(message.optString("topic")) && "error".equals(payload.optString("status")))
                        retry(webSocket);
                    break;
                case "phx_close":
                case "phx_error":
                    retry(webSocket);
                    break;
                default:
                    break;
            }
        }

        @Override public void onClosed(WebSocket webSocket, int code, String reason) { retry(webSocket); }

        @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) { retry(webSocket); }
    }
}
