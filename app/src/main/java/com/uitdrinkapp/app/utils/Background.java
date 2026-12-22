package com.uitdrinkapp.app.utils;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Nullable;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs repository work off the main thread (network is not allowed there) and hands the
 * result back on the main thread. Repositories stay synchronous; screens call them through here.
 */
public final class Background {
    private static final ExecutorService POOL = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String GENERIC_ERROR = "Có lỗi xảy ra, vui lòng thử lại.";

    private Background() { }

    public interface Work<T> { T run() throws Exception; }

    /** Exactly one of result or error is set, unless the work itself returned null. */
    public interface Done<T> { void done(@Nullable T result, @Nullable Exception error); }

    private static volatile boolean inline;

    /**
     * With the data on the device there is no network call, so work runs right away on the caller's
     * thread, as before Supabase; Espresso tests then need no idling resource to wait for it.
     */
    public static void runInline(boolean value) { inline = value; }

    public static <T> void run(Work<T> work, Done<T> done) {
        if (inline) {
            T result;
            try {
                result = work.run();
            } catch (Exception e) {
                done.done(null, e);
                return;
            }
            done.done(result, null);
            return;
        }
        POOL.execute(() -> {
            T result = null;
            Exception error = null;
            try {
                result = work.run();
            } catch (Exception e) {
                error = e;
            }
            T finalResult = result;
            Exception finalError = error;
            MAIN.post(() -> done.done(finalResult, finalError));
        });
    }

    /** What to show the user: server and network messages as written, anything else generic. */
    public static String messageOf(Exception error) {
        boolean readable = error instanceof SupabaseClient.Failure || error instanceof IllegalStateException
                || error instanceof IllegalArgumentException;
        return readable && error.getMessage() != null ? error.getMessage() : GENERIC_ERROR;
    }
}
