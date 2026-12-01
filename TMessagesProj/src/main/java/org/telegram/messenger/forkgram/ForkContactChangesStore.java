/*
 * This file is part of Tele iOS fork.
 */

package org.telegram.messenger.forkgram;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Persistent log of contact changes (name / username / bio / phone / photo changes
 * and block / unblock events of the user's contacts).
 *
 * Entries are stored as a JSON array in the "fork_contact_changes" SharedPreferences
 * file so they survive restarts. Each entry is a JSONObject with the keys:
 * <ul>
 *     <li>"uid"    – user id of the contact (long, 0 when unknown)</li>
 *     <li>"name"   – display name snapshot of the contact (String)</li>
 *     <li>"uname"  – username snapshot of the contact without '@' (String, may be empty)</li>
 *     <li>"field"  – what changed: one of the FIELD_* constants</li>
 *     <li>"from"   – old value (String, may be empty)</li>
 *     <li>"to"     – new value (String, may be empty)</li>
 *     <li>"t"      – when the change was noticed (millis)</li>
 *     <li>"pid"    – id of the new photo, 0 for a removed photo (long)</li>
 *     <li>"fromLoc" – serialized old photo location (String, may be empty)</li>
 *     <li>"toLoc"   – serialized new photo location (String, may be empty)</li>
 * </ul>
 */
public class ForkContactChangesStore {

    public static final String PREFS_NAME = "fork_contact_changes";
    public static final String PREF_KEY_DETAIL_FILTER = "detail_filter";

    private static final String PREF_KEY_ENTRIES = "entries";
    private static final int MAX_ENTRIES = 2000;
    private static final long DUPLICATE_WINDOW_MS = 1500;

    public static final String FIELD_FIRST_NAME = "First Name";
    public static final String FIELD_LAST_NAME = "Last Name";
    public static final String FIELD_USERNAME = "Username";
    public static final String FIELD_PHONE = "Phone";
    public static final String FIELD_BIO = "Bio";
    public static final String FIELD_PHOTO = "Photo";
    public static final String FIELD_BLOCKED = "Blocked";
    public static final String FIELD_UNBLOCKED = "Unblocked";

    private static final ArrayList<JSONObject> entries = new ArrayList<>();
    private static boolean loaded;

    private ForkContactChangesStore() {
    }

    // ======================== recording ========================

    /**
     * Records a generic change of one contact field (name / username / bio / phone / photo).
     * photoId should be the id of the new photo (0 when the photo was removed) and
     * fromPhoto / toPhoto the serialized locations of the old and new photo.
     */
    public static synchronized void recordChange(long userId, String field, String from, String to, TLRPC.FileLocation fromPhoto, TLRPC.FileLocation toPhoto, long photoId) {
        try {
            if (userId <= 0 || field == null || field.length() == 0) {
                return;
            }
            load();
            long now = System.currentTimeMillis();
            JSONObject last = entries.isEmpty() ? null : entries.get(0);
            if (last != null
                    && last.optLong("uid", 0) == userId
                    && field.equals(last.optString("field", ""))
                    && now - last.optLong("t", 0) < DUPLICATE_WINDOW_MS) {
                return;
            }
            TLRPC.User user = findUser(userId);
            JSONObject entry = new JSONObject();
            entry.put("uid", userId);
            entry.put("name", user != null ? UserObject.getUserName(user) : "");
            entry.put("uname", user != null ? UserObject.getPublicUsername(user) : "");
            entry.put("field", field);
            entry.put("from", from != null ? from : "");
            entry.put("to", to != null ? to : "");
            entry.put("t", now);
            entry.put("pid", photoId);
            entry.put("fromLoc", serializeFileLocation(fromPhoto));
            entry.put("toLoc", serializeFileLocation(toPhoto));
            entries.add(0, entry);
            trim();
            save();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    /** Records that the contact with the given user id was blocked. */
    public static synchronized void recordBlocked(long userId) {
        recordChange(userId, FIELD_BLOCKED, "", "", null, null, 0);
    }

    /** Records that the contact with the given user id was unblocked. */
    public static synchronized void recordUnblocked(long userId) {
        recordChange(userId, FIELD_UNBLOCKED, "", "", null, null, 0);
    }

    // ======================== reading ========================

    /** Returns every recorded change, newest first. */
    public static synchronized ArrayList<JSONObject> getEntries() {
        load();
        return new ArrayList<>(entries);
    }

    /** Returns all recorded changes of the contacts with the given user ids or usernames, newest first. */
    public static synchronized ArrayList<JSONObject> getEntriesFor(Collection<Long> userIds, Collection<String> usernames) {
        load();
        Set<Long> ids = userIds != null ? new HashSet<>(userIds) : new HashSet<>();
        Set<String> names = usernames != null ? new HashSet<>(usernames) : new HashSet<>();
        ArrayList<JSONObject> result = new ArrayList<>();
        for (int a = 0; a < entries.size(); a++) {
            JSONObject entry = entries.get(a);
            if (ids.contains(entry.optLong("uid", 0))) {
                result.add(entry);
                continue;
            }
            String uname = entry.optString("uname", "");
            if (names.contains(uname) || names.contains("@" + uname)) {
                result.add(entry);
            }
        }
        return result;
    }

    /** Number of recorded changes of the contacts with the given user ids or usernames. */
    public static synchronized int getEntriesCountFor(Collection<Long> userIds, Collection<String> usernames) {
        return getEntriesFor(userIds, usernames).size();
    }

    /** Total number of recorded changes. */
    public static synchronized int getEntriesCount() {
        load();
        return entries.size();
    }

    /** Summary line for the fork settings row: "No changes yet" or "%1$d changes". */
    public static String getSummaryString() {
        int count = getEntriesCount();
        if (count == 0) {
            return LocaleController.getString(R.string.ContactChangesNone);
        }
        return LocaleController.formatString(R.string.ContactChangesCount, count);
    }

    // ======================== deleting ========================

    /** Deletes a single entry. Returns true when the entry was removed. */
    public static synchronized boolean deleteEntry(JSONObject entry) {
        try {
            load();
            if (entry == null) {
                return false;
            }
            long time = entry.optLong("t", 0);
            String field = entry.optString("field", "");
            long uid = entry.optLong("uid", 0);
            for (int a = 0; a < entries.size(); a++) {
                JSONObject other = entries.get(a);
                if (other.optLong("t", 0) == time && other.optLong("uid", 0) == uid && field.equals(other.optString("field", ""))) {
                    entries.remove(a);
                    save();
                    return true;
                }
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
        return false;
    }

    /** Deletes all entries of the contacts with the given user ids or usernames. Returns the number of removed entries. */
    public static synchronized int deleteEntriesFor(Collection<Long> userIds, Collection<String> usernames) {
        try {
            load();
            Set<Long> ids = userIds != null ? new HashSet<>(userIds) : new HashSet<>();
            Set<String> names = usernames != null ? new HashSet<>(usernames) : new HashSet<>();
            ArrayList<JSONObject> kept = new ArrayList<>();
            int removed = 0;
            for (int a = 0; a < entries.size(); a++) {
                JSONObject entry = entries.get(a);
                boolean matches = ids.contains(entry.optLong("uid", 0));
                if (!matches) {
                    String uname = entry.optString("uname", "");
                    matches = names.contains(uname) || names.contains("@" + uname);
                }
                if (matches) {
                    removed++;
                } else {
                    kept.add(entry);
                }
            }
            if (removed > 0) {
                entries.clear();
                entries.addAll(kept);
                save();
            }
            return removed;
        } catch (Throwable t) {
            FileLog.e(t);
            return 0;
        }
    }

    /** Deletes every recorded change. */
    public static synchronized void clear() {
        try {
            load();
            entries.clear();
            save();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    // ======================== helpers ========================

    /**
     * Display name used to key and show a contact in the change log.
     * Matching against stored names also accepts "@" + username.
     */
    public static String getDisplayName(TLRPC.User user) {
        if (user == null) {
            return "?";
        }
        String name = UserObject.getUserName(user);
        if (name == null || name.length() == 0) {
            String username = UserObject.getPublicUsername(user);
            if (username != null && username.length() > 0) {
                return "@" + username;
            }
            return "?" + user.id;
        }
        return name;
    }

    /** Looks a user up by id in any activated account. */
    public static TLRPC.User findUser(long userId) {
        if (userId <= 0) {
            return null;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            try {
                TLRPC.User user = MessagesController.getInstance(a).getUser(userId);
                if (user != null) {
                    return user;
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
        return null;
    }

    /** Looks the first resolvable user up in a set of candidate ids across all activated accounts. */
    public static TLRPC.User findUserByUserIds(Collection<Long> userIds) {
        if (userIds == null) {
            return null;
        }
        for (Long userId : userIds) {
            if (userId == null) {
                continue;
            }
            TLRPC.User user = findUser(userId);
            if (user != null) {
                return user;
            }
        }
        return null;
    }

    /** Looks a user up by stored display name or "@username" across the contacts of all activated accounts. */
    public static TLRPC.User findUserByName(String name) {
        if (name == null || name.length() == 0 || "?".equals(name)) {
            return null;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            try {
                ContactsController contactsController = ContactsController.getInstance(a);
                MessagesController messagesController = MessagesController.getInstance(a);
                ArrayList<TLRPC.TL_contact> contacts = contactsController.contacts;
                for (int b = 0; b < contacts.size(); b++) {
                    TLRPC.User user = messagesController.getUser(contacts.get(b).user_id);
                    if (user == null) {
                        continue;
                    }
                    if (name.equals(getDisplayName(user)) || name.equals("@" + UserObject.getPublicUsername(user))) {
                        return user;
                    }
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
        return null;
    }

    /** Resolves a user id for a stored contact name, preferring an already known mapping. */
    public static long findUserIdForName(String name) {
        if (name == null || name.length() == 0 || "?".equals(name)) {
            return 0;
        }
        TLRPC.User user = findUserByName(name);
        return user != null ? user.id : 0;
    }

    /** Formats the timestamp of an entry for display. */
    public static String formatDate(long timestamp) {
        try {
            return LocaleController.getInstance().getFormatterYearMax().format(timestamp);
        } catch (Throwable t) {
            FileLog.e(t);
            return "";
        }
    }

    /** Stable color for a contact name, used for fallback avatar circles and timeline dots. */
    public static int getAvatarColor(String name) {
        int hash = 0;
        if (name != null) {
            for (int a = 0; a < name.length(); a++) {
                hash = (hash * 31) + name.charAt(a);
            }
        }
        return android.graphics.Color.HSVToColor(new float[]{(Math.abs(hash) % 360) / 360.0f, 0.45f, 0.62f});
    }

    /**
     * Reads the saved per-contact filter (an index into the filter list, 0..8)
     * from the "fork_contact_changes" preferences.
     */
    public static int getDetailFilter(int defaultValue) {
        try {
            int filter = ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(PREF_KEY_DETAIL_FILTER, defaultValue);
            if (filter < 0 || filter > 8) {
                return 0;
            }
            return filter;
        } catch (Throwable t) {
            FileLog.e(t);
            return 0;
        }
    }

    /** Saves the per-contact filter under "fork_contact_changes" → "detail_filter". */
    public static void setDetailFilter(int filter) {
        try {
            ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(PREF_KEY_DETAIL_FILTER, filter).apply();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    // ======================== photo locations ========================

    /** Serializes a photo location for storage in an entry. Returns an empty string when null. */
    public static String serializeFileLocation(TLRPC.FileLocation location) {
        if (location == null) {
            return "";
        }
        try {
            JSONObject json = new JSONObject();
            json.put("dc", location.dc_id);
            json.put("volume", location.volume_id);
            json.put("local", location.local_id);
            json.put("secret", location.secret);
            if (location.file_reference != null && location.file_reference.length > 0) {
                json.put("ref", Base64.encodeToString(location.file_reference, Base64.NO_WRAP));
            }
            return json.toString();
        } catch (Throwable t) {
            FileLog.e(t);
            return "";
        }
    }

    /** Restores a photo location previously stored by {@link #serializeFileLocation}. */
    public static TLRPC.FileLocation parseFileLocation(String data) {
        if (data == null || data.length() == 0) {
            return null;
        }
        try {
            JSONObject json = new JSONObject(data);
            TLRPC.TL_fileLocation_layer97 location = new TLRPC.TL_fileLocation_layer97();
            location.dc_id = json.optInt("dc", 0);
            location.volume_id = json.optLong("volume", 0);
            location.local_id = json.optInt("local", 0);
            location.secret = json.optLong("secret", 0);
            String ref = json.optString("ref", null);
            if (ref != null && ref.length() > 0) {
                location.file_reference = Base64.decode(ref, Base64.NO_WRAP);
            }
            return location;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    // ======================== persistence ========================

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            String json = ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(PREF_KEY_ENTRIES, null);
            if (json == null || json.length() == 0) {
                return;
            }
            JSONArray array = new JSONArray(json);
            for (int a = 0; a < array.length(); a++) {
                JSONObject entry = array.optJSONObject(a);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static void save() {
        try {
            JSONArray array = new JSONArray();
            for (int a = 0; a < entries.size(); a++) {
                array.put(entries.get(a));
            }
            ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(PREF_KEY_ENTRIES, array.toString()).apply();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static void trim() {
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
    }
}
