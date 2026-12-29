package studio.synapse.tokenscode;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class Account {
    static final String SITE = "https://22372-tokens.y5.s1dev.ru";
    private static final String KEY = "tokens.device.v1";
    final SharedPreferences prefs;

    Account(Context context) {
        prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE);
    }

    static final class Status extends Exception {
        final int code;
        Status(int code) { this.code = code; }
    }

    static JSONObject post(String action, String secret) throws Exception {
        HttpsURLConnection http = (HttpsURLConnection) new URL(SITE + "/api/tokens/device/" + action).openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(12000);
            http.setReadTimeout(14000);
            http.setUseCaches(false);
            http.setRequestMethod("POST");
            http.setRequestProperty("Accept", "application/json");
            http.setRequestProperty("X-Tokens-Client", "android");
            if (secret != null) http.setRequestProperty("Authorization", "Bearer " + secret);
            int status = http.getResponseCode();
            if (status != 200 && status != 201) throw new Status(status);
            try (InputStream input = http.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] chunk = new byte[2048];
                for (int n; (n = input.read(chunk)) != -1;) {
                    if (data.size() + n > 32768) throw new Status(500);
                    data.write(chunk, 0, n);
                }
                return new JSONObject(data.toString("UTF-8"));
            }
        } finally { http.disconnect(); }
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) return (SecretKey) store.getKey(KEY, null);
        KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    void save(String value) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
        if (!prefs.edit().putString("iv", Base64.encodeToString(c.getIV(), Base64.NO_WRAP))
                .putString("session", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) throw new Status(500);
    }

    String read() throws Exception {
        String data = prefs.getString("session", null);
        if (data == null) return null;
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
                Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(data, Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
}
