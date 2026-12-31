package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DrGramPluginManager {

    public interface Callback {
        void onResult(Result result);
    }

    public static final class Result {
        public final boolean success;
        public final String message;
        public final String data;

        Result(boolean success, String message, String data) {
            this.success = success;
            this.message = message;
            this.data = data == null ? "" : data;
        }
    }

    private static final String PREFS = "drgram_plugin_manager";
    private static final String REPOSITORIES_KEY = "repositories";
    private static final int MAX_PLUGIN_BYTES = 2 * 1024 * 1024;
    private static final int MAX_INDEX_BYTES = 512 * 1024;
    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "DoctorGram-Plugins");
        thread.setDaemon(true);
        return thread;
    });

    private static boolean initialized;
    private static boolean initializationScheduled;
    private static PyObject engine;

    private DrGramPluginManager() {
    }

    public static File getPluginDirectory(Context context) {
        File directory = new File(context.getApplicationContext().getFilesDir(), "doctorgram/plugins");
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Could not create plugin directory");
        return directory;
    }

    public static boolean initialize(Context context) {
        synchronized (LOCK) {
            if (initialized) return true;
            try {
                Context appContext = context.getApplicationContext();
                if (!Python.isStarted()) Python.start(new AndroidPlatform(appContext));
                engine = Python.getInstance().getModule("drgram_plugin_runtime");
                engine.callAttr("initialize", getPluginDirectory(appContext).getAbsolutePath());
                engine.callAttr("load_enabled_plugins");
                initialized = true;
                return true;
            } catch (Throwable error) {
                FileLog.e(error);
                initialized = false;
                engine = null;
                return false;
            }
        }
    }

    public static void initializeAsync(Context context, String eventName, String payloadJson) {
        Context appContext = context.getApplicationContext();
        synchronized (LOCK) {
            if (initialized || initializationScheduled) return;
            initializationScheduled = true;
        }
        IO.execute(() -> {
            boolean ready = initialize(appContext);
            synchronized (LOCK) {
                initializationScheduled = false;
            }
            if (ready && eventName != null && !eventName.isEmpty()) {
                try {
                    call("emit", eventName, payloadJson == null ? "{}" : payloadJson);
                } catch (Throwable error) {
                    FileLog.e(error);
                }
            }
        });
    }

    private static String call(String method, Object... args) {
        synchronized (LOCK) {
            if (!initialized || engine == null) throw new IllegalStateException("Plugin runtime is not initialized");
            PyObject value = engine.callAttr(method, args);
            return value == null ? "" : value.toString();
        }
    }

    public static String getInstalledPluginsJson(Context context) {
        if (!initialize(context)) return "[]";
        try { return call("list_plugins"); }
        catch (Throwable error) { FileLog.e(error); return "[]"; }
    }

    public static void reloadPlugins(Context context) {
        if (!initialize(context)) return;
        try { call("load_enabled_plugins"); }
        catch (Throwable error) { FileLog.e(error); }
    }

    public static boolean setPluginEnabled(Context context, String pluginId, boolean enabled) {
        if (!initialize(context)) return false;
        try { return new JSONObject(call("set_enabled", pluginId, enabled)).optBoolean("ok", false); }
        catch (Throwable error) { FileLog.e(error); return false; }
    }

    public static boolean uninstallPlugin(Context context, String pluginId) {
        if (!initialize(context)) return false;
        try { return new JSONObject(call("uninstall_plugin", pluginId)).optBoolean("ok", false); }
        catch (Throwable error) { FileLog.e(error); return false; }
    }

    public static String getPluginSettingsJson(Context context, String pluginId) {
        if (!initialize(context)) return "[]";
        try { return call("settings_for", pluginId); }
        catch (Throwable error) { FileLog.e(error); return "[]"; }
    }

    public static boolean setPluginSetting(Context context, String pluginId, String key, Object value) {
        if (!initialize(context)) return false;
        try { return new JSONObject(call("set_setting", pluginId, key, value)).optBoolean("ok", false); }
        catch (Throwable error) { FileLog.e(error); return false; }
    }

    public static void dispatchEvent(String eventName, String payloadJson) {
        synchronized (LOCK) {
            if (!initialized || engine == null) return;
        }
        IO.execute(() -> {
            try { call("emit", eventName, payloadJson == null ? "{}" : payloadJson); }
            catch (Throwable error) { FileLog.e(error); }
        });
    }

    public static Set<String> getRepositories(Context context) {
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new HashSet<>(prefs.getStringSet(REPOSITORIES_KEY, new HashSet<>()));
    }

    public static boolean addRepository(Context context, String url) {
        if (url == null || !url.startsWith("https://") || !url.contains("extera-plugins.json")) return false;
        Set<String> repositories = getRepositories(context);
        repositories.add(url.trim());
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(REPOSITORIES_KEY, repositories).apply();
        return true;
    }

    public static void removeRepository(Context context, String url) {
        Set<String> repositories = getRepositories(context);
        repositories.remove(url);
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(REPOSITORIES_KEY, repositories).apply();
    }

    public static void installFromUrl(Context context, String pluginUrl, Callback callback) {
        Context appContext = context.getApplicationContext();
        IO.execute(() -> {
            Result result;
            File temporary = null;
            try {
                temporary = downloadToFile(pluginUrl, getPluginDirectory(appContext), MAX_PLUGIN_BYTES);
                if (!initialize(appContext)) throw new IllegalStateException("Python runtime could not start");
                JSONObject validation = new JSONObject(call("validate_plugin_file", temporary.getAbsolutePath()));
                if (!validation.optBoolean("ok", false)) throw new IllegalArgumentException(validation.optString("error", "Invalid plugin"));
                JSONObject installed = new JSONObject(call("install_plugin", temporary.getAbsolutePath()));
                if (!installed.optBoolean("ok", false)) throw new IllegalStateException(installed.optString("error", "Plugin installation failed"));
                String pluginId = installed.getJSONObject("plugin").getString("id");
                JSONObject enabled = new JSONObject(call("set_enabled", pluginId, true));
                if (!enabled.optBoolean("ok", false)) throw new IllegalStateException(enabled.optString("error", "Plugin could not be enabled"));
                result = new Result(true, "Plugin installed and enabled", installed.toString());
            } catch (Throwable error) {
                FileLog.e(error);
                result = new Result(false, error.getMessage() == null ? "Plugin installation failed" : error.getMessage(), "");
            } finally {
                if (temporary != null && temporary.exists()) temporary.delete();
            }
            Result completed = result;
            if (callback != null) MAIN.post(() -> callback.onResult(completed));
        });
    }

    public static void fetchCatalog(String indexUrl, Callback callback) {
        IO.execute(() -> {
            Result result;
            try {
                JSONObject root = new JSONObject(downloadText(indexUrl, MAX_INDEX_BYTES));
                JSONArray entries = root.optJSONArray("plugins");
                if (entries == null) entries = new JSONArray();
                JSONArray output = new JSONArray();
                URI base = URI.create(indexUrl);
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject entry = entries.optJSONObject(i);
                    if (entry == null) continue;
                    String file = entry.optString("file", "");
                    if (!file.startsWith("https://")) {
                        if (file.isEmpty()) continue;
                        file = base.resolve(file).toString();
                    }
                    if (!file.startsWith("https://")) continue;
                    JSONObject card = new JSONObject(entry.toString());
                    card.put("download_url", file);
                    output.put(card);
                }
                JSONObject catalog = new JSONObject();
                catalog.put("name", root.optString("name", "Plugin repository"));
                catalog.put("author", root.optString("author", ""));
                catalog.put("plugins", output);
                result = new Result(true, "Catalog loaded", catalog.toString());
            } catch (Throwable error) {
                FileLog.e(error);
                result = new Result(false, error.getMessage() == null ? "Could not load repository" : error.getMessage(), "");
            }
            Result completed = result;
            if (callback != null) MAIN.post(() -> callback.onResult(completed));
        });
    }

    private static File downloadToFile(String address, File directory, int maxBytes) throws Exception {
        HttpURLConnection connection = openHttps(address);
        File output = File.createTempFile("drgram-plugin-", ".plugin", directory);
        try (InputStream input = connection.getInputStream(); FileOutputStream stream = new FileOutputStream(output)) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) throw new IllegalArgumentException("Plugin exceeds the 2 MB limit");
                stream.write(buffer, 0, count);
            }
            stream.flush();
        } catch (Throwable error) {
            output.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
        return output;
    }

    private static String downloadText(String address, int maxBytes) throws Exception {
        HttpURLConnection connection = openHttps(address);
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) throw new IllegalArgumentException("Repository index is too large");
                output.write(buffer, 0, count);
            }
            return output.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection openHttps(String address) throws Exception {
        if (address == null || !address.startsWith("https://")) throw new IllegalArgumentException("HTTPS required");
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "DoctorGram-PluginManager");
        connection.setRequestProperty("Accept", "application/json, text/plain, */*");
        int status = connection.getResponseCode();
        if (!"https".equalsIgnoreCase(connection.getURL().getProtocol())) {
            connection.disconnect();
            throw new IllegalArgumentException("Redirects to non-HTTPS sources are blocked");
        }
        if (status < 200 || status >= 300) {
            connection.disconnect();
            throw new IllegalStateException("Server returned HTTP " + status);
        }
        return connection;
    }
}
