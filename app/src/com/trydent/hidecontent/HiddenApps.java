package com.trydent.hidecontent;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The apps whose Overview content is hidden, as "package:userId" (a clone app in another user is
 * separate). Kept in the launcher's device-protected prefs so it survives reboots.
 */
final class HiddenApps {
    private static final String PREFS = "com.trydent.hidecontent";
    private static final String KEY = "hidden";

    private final SharedPreferences prefs;
    private final Set<String> hidden = ConcurrentHashMap.newKeySet();

    HiddenApps(Context context) {
        prefs = context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        hidden.addAll(prefs.getStringSet(KEY, Collections.emptySet()));
    }

    static String key(String pkg, int userId) {
        return pkg + ":" + userId;
    }

    boolean isHidden(String pkg, int userId) {
        return pkg != null && hidden.contains(key(pkg, userId));
    }

    /** Flips the app's state, saves it and returns true if it is now hidden. */
    boolean toggle(String pkg, int userId) {
        String k = key(pkg, userId);
        boolean nowHidden = hidden.add(k);
        if (!nowHidden) hidden.remove(k);
        prefs.edit().putStringSet(KEY, new HashSet<>(hidden)).apply();
        return nowHidden;
    }

    Set<String> all() {
        return Collections.unmodifiableSet(hidden);
    }
}
