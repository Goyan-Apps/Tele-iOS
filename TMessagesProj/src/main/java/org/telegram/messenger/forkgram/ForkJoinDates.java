package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// Tele iOS: "Joined Date" support. For channels and groups the real creation date is
// exposed by the API (chat.date). Telegram has no registration date for users, so the
// app records locally – on first sighting only – when a user was first seen, and shows
// that date as an approximation. Everything is stored on this device only.
public class ForkJoinDates {

    private static final String SEEN_KEY = "fork_join_dates_seen";

    private static JSONObject seenCache;
    private static boolean seenCacheLoaded;

    public static boolean isEnabled() {
        try {
            return MessagesController.getGlobalMainSettings().getBoolean("fork_join_dates", true);
        } catch (Exception e) {
            return true;
        }
    }

    public static long getChannelJoinDate(TLRPC.Chat chat) {
        if (chat == null) {
            return 0;
        }
        return chat.date;
    }

    public static void recordSeen(long userId) {
        if (userId == 0) {
            return;
        }
        try {
            JSONObject map = loadSeenMap();
            String key = String.valueOf(userId);
            if (map.has(key)) {
                return;
            }
            map.put(key, System.currentTimeMillis() / 1000L);
            saveSeenMap(map);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static Long getApproxJoinDate(long userId) {
        if (userId == 0) {
            return null;
        }
        try {
            JSONObject map = loadSeenMap();
            String key = String.valueOf(userId);
            if (!map.has(key)) {
                return null;
            }
            return map.getLong(key);
        } catch (Exception e) {
            return null;
        }
    }

    public static String formatDate(long seconds) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            return format.format(new Date(seconds * 1000L));
        } catch (Exception e) {
            return "";
        }
    }

    private static JSONObject loadSeenMap() {
        if (seenCacheLoaded && seenCache != null) {
            return seenCache;
        }
        JSONObject map = new JSONObject();
        try {
            SharedPreferences preferences = MessagesController.getGlobalMainSettings();
            map = new JSONObject(preferences.getString(SEEN_KEY, "{}"));
        } catch (Exception e) {
            FileLog.e(e);
        }
        seenCache = map;
        seenCacheLoaded = true;
        return seenCache;
    }

    private static void saveSeenMap(JSONObject map) {
        seenCache = map;
        seenCacheLoaded = true;
        try {
            MessagesController.getGlobalMainSettings().edit().putString(SEEN_KEY, map.toString()).apply();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
