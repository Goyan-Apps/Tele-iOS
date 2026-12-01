package org.telegram.messenger.forkgram;

import android.content.SharedPreferences;
import android.util.SparseArray;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ForkHiddenChatsFragment;
import org.telegram.ui.ForkPinCodeFragment;

import java.io.File;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

// Tele iOS: hidden chats support (b78 fork feature) – per-account hidden dialog
// ids protected by a 4-digit PIN. Entry points: dialog selection menu item and
// Tele iOS settings row.
public class HiddenChatsHelper {

    private static final SparseArray<Set<Long>> cache = new SparseArray<>();

    public static void hide(BaseFragment fragment, ArrayList<Long> dialogIds, Runnable onDone) {
        if (fragment == null || dialogIds == null || dialogIds.isEmpty()) {
            return;
        }
        final int account = fragment.getCurrentAccount();
        if (!hasPin(account)) {
            fragment.presentFragment(new ForkPinCodeFragment(
                    LocaleController.getString(R.string.ForkgramSetPinTitle),
                    LocaleController.getString(R.string.ForkgramSetPinText),
                    code -> {
                        getPrefs(account).edit().putString("pin_hash", hash(code)).apply();
                        doHide(fragment, account, dialogIds, onDone);
                    }));
        } else {
            doHide(fragment, account, dialogIds, onDone);
        }
    }

    private static void doHide(BaseFragment fragment, int account, ArrayList<Long> dialogIds, Runnable onDone) {
        HashSet<Long> ids = new HashSet<>(getHiddenIds(account));
        ids.addAll(dialogIds);
        setHiddenIds(account, ids);
        if (onDone != null) {
            onDone.run();
        }
        String text;
        if (dialogIds.size() == 1) {
            text = LocaleController.getString(R.string.ForkgramChatHidden);
        } else {
            text = LocaleController.formatString("ForkgramChatsHidden", R.string.ForkgramChatsHidden, dialogIds.size());
        }
        org.telegram.ui.Components.BulletinFactory.of(fragment)
                .createSimpleBulletin(R.raw.done, text).show();
    }

    /** Removes hidden dialogs from the given list (b78: j71.f). */
    public static ArrayList<TLRPC.Dialog> filter(int account, ArrayList<TLRPC.Dialog> dialogs) {
        Set<Long> hidden = getHiddenIds(account);
        if (!hidden.isEmpty() && dialogs != null && !dialogs.isEmpty()) {
            ArrayList<TLRPC.Dialog> result = new ArrayList<>(dialogs.size());
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog dialog = dialogs.get(i);
                if (dialog == null || !hidden.contains(dialog.id)) {
                    result.add(dialog);
                }
            }
            return result;
        }
        return dialogs;
    }

    public static Set<Long> getHiddenIds(int account) {
        Set<Long> cached = cache.get(account);
        if (cached != null) {
            return cached;
        }
        Set<String> stored = getPrefs(account).getStringSet("ids", null);
        HashSet<Long> ids = new HashSet<>();
        if (stored != null) {
            for (String s : stored) {
                try {
                    ids.add(Long.parseLong(s));
                } catch (Exception ignore) {
                }
            }
        }
        cache.put(account, ids);
        return ids;
    }

    public static boolean hasPin(int account) {
        return getPrefs(account).contains("pin_hash");
    }

    private static String hash(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("forkgram::" + code).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(code.hashCode());
        }
    }

    /** Opens the hidden chats list (PIN protected when set). */
    public static void open(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        final int account = fragment.getCurrentAccount();
        if (!hasPin(account)) {
            if (getHiddenIds(account).isEmpty()) {
                org.telegram.ui.Components.BulletinFactory.of(fragment)
                        .createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.ForkgramNoHiddenChatsYet)).show();
                return;
            }
            fragment.presentFragment(new ForkHiddenChatsFragment());
            return;
        }
        fragment.presentFragment(new ForkPinCodeFragment(
                LocaleController.getString(R.string.ForkgramEnterPinTitle),
                LocaleController.getString(R.string.ForkgramEnterPinText),
                code -> hash(code).equals(getPrefs(account).getString("pin_hash", null)),
                () -> fragment.presentFragment(new ForkHiddenChatsFragment())));
    }

    public static boolean verifyPin(int account, String code) {
        String stored = getPrefs(account).getString("pin_hash", null);
        return stored != null && hash(code).equals(stored);
    }

    public static void setPin(int account, String code) {
        getPrefs(account).edit().putString("pin_hash", hash(code)).apply();
    }

    public static void setHiddenIds(int account, Set<Long> ids) {
        HashSet<String> stored = new HashSet<>();
        for (Long id : ids) {
            stored.add(String.valueOf(id));
        }
        getPrefs(account).edit().putStringSet("ids", stored).apply();
        cache.put(account, new HashSet<>(ids));
    }

    public static int hiddenCount(int account) {
        return getHiddenIds(account).size();
    }

    private static SharedPreferences getPrefs(int account) {
        return ApplicationLoader.applicationContext.getSharedPreferences("fork_hiddenchats_" + account, 0);
    }
}
