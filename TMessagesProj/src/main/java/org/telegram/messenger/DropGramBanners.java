package org.telegram.messenger;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/**
 * DropGram profile banners. Read-only, no auth. Server: https://png.dropgrams.com
 *   GET /{id}.json -> {"id", "png", "gif", "nothing"}
 *   GET /{id}.png | /{id}.gif -> image bytes
 * Ids: user = user id, basic group = -chatId, channel/supergroup = -1000000000000 - channelId.
 * Results are cached in memory for the session only (never written to disk).
 */
public class DropGramBanners {

    public interface Callback {
        void onBanner(long serverId, Drawable drawable);
    }

    private static final String BASE_URL = "https://png.dropgrams.com/";
    private static final long CHANNEL_OFFSET = -1000000000000L;
    private static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;

    private static final HashMap<Long, Drawable> cache = new HashMap<>();
    private static final HashMap<Long, Boolean> empty = new HashMap<>();

    public static long userServerId(long userId) {
        return userId;
    }

    public static long chatServerId(long chatId) {
        return -chatId;
    }

    public static long channelServerId(long channelId) {
        return CHANNEL_OFFSET - channelId;
    }

    /**
     * Loads the banner for serverId in the background. The callback runs on the UI thread
     * only when a banner exists. Failures show nothing and are not cached, so a later
     * open can retry.
     */
    public static void load(long serverId, Callback callback) {
        synchronized (cache) {
            if (empty.containsKey(serverId)) {
                return;
            }
            Drawable cached = cache.get(serverId);
            if (cached != null) {
                AndroidUtilities.runOnUIThread(() -> callback.onBanner(serverId, cached));
                return;
            }
        }
        Utilities.globalQueue.postRunnable(() -> {
            Outcome outcome = fetch(serverId);
            synchronized (cache) {
                if (outcome.cacheable) {
                    if (outcome.drawable == null) {
                        empty.put(serverId, Boolean.TRUE);
                    } else {
                        cache.put(serverId, outcome.drawable);
                    }
                }
            }
            if (outcome.drawable != null) {
                AndroidUtilities.runOnUIThread(() -> callback.onBanner(serverId, outcome.drawable));
            }
        });
    }

    private static class Outcome {
        final Drawable drawable;
        final boolean cacheable;

        Outcome(Drawable drawable, boolean cacheable) {
            this.drawable = drawable;
            this.cacheable = cacheable;
        }
    }

    private static Outcome fetch(long serverId) {
        try {
            byte[] jsonBytes = get(BASE_URL + serverId + ".json");
            JSONObject json = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8));
            if (json.optBoolean("nothing", false)) {
                return new Outcome(null, true);
            }
            boolean gif = json.optBoolean("gif", false);
            boolean png = json.optBoolean("png", false);
            if (!gif && !png) {
                return new Outcome(null, true);
            }
            byte[] imageBytes = get(BASE_URL + serverId + (gif ? ".gif" : ".png"));
            Drawable drawable = gif ? decodeGif(imageBytes) : decodeBitmap(imageBytes);
            return new Outcome(drawable, drawable != null);
        } catch (Throwable e) {
            FileLog.e(e);
            return new Outcome(null, false);
        }
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("http " + code);
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                int total = 0;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_IMAGE_BYTES) {
                        throw new IOException("banner too large");
                    }
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Drawable decodeBitmap(byte[] bytes) {
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bitmap == null) {
            return null;
        }
        return new BitmapDrawable(ApplicationLoader.applicationContext.getResources(), bitmap);
    }

    /** Animated when the platform supports it (API 28+), otherwise the first frame. */
    private static Drawable decodeGif(byte[] bytes) {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                Drawable drawable = android.graphics.ImageDecoder.decodeDrawable(
                        android.graphics.ImageDecoder.createSource(ByteBuffer.wrap(bytes)));
                if (drawable instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) drawable).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                }
                return drawable;
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        return decodeBitmap(bytes);
    }
}
