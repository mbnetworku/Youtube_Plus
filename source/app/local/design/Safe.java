package app.local.design;

import android.content.Context;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Keeps the keys to the user's Google accounts in small encrypted files, in the folder of the app that
 * no other app can read and that is never part of a backup. What opens the files stands in Android's
 * own key store and never leaves it, so a copy of the files is of no use on another phone.
 */
final class Safe {
    private static final String STORE = "AndroidKeyStore", METHOD = "AES/GCM/NoPadding";
    private static final int START_LENGTH = 12, CHECK_BITS = 128;
    /** Android's key store is sometimes busy for a moment: how often a file is tried. */
    private static final int TRIES = 4;
    /** What was read last of each file: first the state of the file at that time, then its text. */
    private static final Map<String, String[]> READ = new HashMap<>();

    private Safe() {
    }

    /** What a file holds, or an empty object when it is not there. The sign-in screen can change it from its own process. */
    static synchronized JSONObject read(Context context, String name) {
        File file = file(context, name);
        if (file.length() == 0) return new JSONObject();
        String state = file.lastModified() + " " + file.length();
        String[] last = READ.get(name);
        if (last == null || !last[0].equals(state)) {
            String text = open(file);
            if (text == null) return new JSONObject();
            last = new String[] {state, text};
            READ.put(name, last);
        }
        try {
            return new JSONObject(last[1]);
        } catch (JSONException e) {
            Log.e(Setup.TAG, "a saved file is damaged: " + name, e);
            return new JSONObject();
        }
    }

    /** Encrypts and saves a file. The old one stays until the new one is complete. */
    static synchronized void write(Context context, String name, JSONObject content) throws IOException {
        File file = file(context, name), next = new File(file.getPath() + ".new");
        byte[] secret = encrypt(file.getName(), content.toString().getBytes(StandardCharsets.UTF_8));
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(secret);
            out.getFD().sync();
        }
        if (!next.renameTo(file)) throw new IOException("could not replace the file");
        READ.remove(name);
    }

    /** Deletes a file and its key. */
    static synchronized void remove(Context context, String name) {
        File file = file(context, name);
        file.delete();
        READ.remove(name);
        try {
            store().deleteEntry(file.getName());
        } catch (Exception e) {
            Log.w(Setup.TAG, "could not delete a key", e);
        }
    }

    /** Encrypts with the key of a file. The result starts with the random part that is needed to open it. */
    private static byte[] encrypt(String key, byte[] content) throws IOException {
        for (boolean renew = false; ; renew = true) {
            try {
                Cipher cipher = Cipher.getInstance(METHOD);
                cipher.init(Cipher.ENCRYPT_MODE, renew ? newKey(key) : key(key));
                byte[] start = cipher.getIV(), secret = cipher.doFinal(content);
                if (start.length != START_LENGTH) throw new IOException("unexpected form");
                byte[] all = Arrays.copyOf(start, START_LENGTH + secret.length);
                System.arraycopy(secret, 0, all, START_LENGTH, secret.length);
                return all;
            } catch (Exception e) {
                // There is no key yet, or Android can no longer use it. The whole file is written anew, so a new key loses nothing.
                if (renew) throw new IOException("could not encrypt", e);
            }
        }
    }

    /** Reads and decrypts a file. Returns null when it cannot be opened. */
    private static String open(File file) {
        for (int attempt = 1; ; attempt++) {
            try {
                byte[] all = Files.readAllBytes(file.toPath());
                Cipher cipher = Cipher.getInstance(METHOD);
                cipher.init(Cipher.DECRYPT_MODE, key(file.getName()), new GCMParameterSpec(CHECK_BITS, all, 0, START_LENGTH));
                return new String(cipher.doFinal(all, START_LENGTH, all.length - START_LENGTH), StandardCharsets.UTF_8);
            } catch (Exception e) {
                if (attempt == TRIES) {
                    Log.e(Setup.TAG, "could not open " + file.getName(), e);
                    return null;
                }
                SystemClock.sleep(100);
            }
        }
    }

    /** Android's key store. */
    private static KeyStore store() throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        return store;
    }

    /** The key of a file. */
    private static SecretKey key(String name) throws Exception {
        SecretKey key = (SecretKey) store().getKey(name, null);
        if (key == null) throw new IOException("no key");
        return key;
    }

    /** Makes a new key for a file, in place of an old one. */
    private static SecretKey newKey(String name) throws Exception {
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        maker.init(new KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return maker.generateKey();
    }

    /** Where a file stands. Android never puts this folder into a backup. */
    private static File file(Context context, String name) {
        return new File(context.getNoBackupFilesDir(), "local_design_" + name);
    }
}
