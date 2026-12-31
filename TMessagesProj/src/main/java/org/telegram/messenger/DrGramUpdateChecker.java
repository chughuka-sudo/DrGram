package org.telegram.messenger;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.lang.ref.WeakReference;
import android.widget.Toast;

public final class DrGramUpdateChecker {

    private static final String RELEASE_API = "https://api.github.com/repos/chughuka-sudo/DrGram/releases/latest";
    private static final String PREFS = "drgram_release_updates";
    private static final long CHECK_INTERVAL = 6L * 60L * 60L * 1000L;

    private DrGramUpdateChecker() {
    }

    public static void checkNow(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || ApplicationLoader.isStandaloneBuild()) return;
        Thread thread = new Thread(() -> {
            ReleaseInfo release = fetchLatestRelease();
            AndroidUtilities.runOnUIThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (release == null) {
                    Toast.makeText(activity, LocaleController.getString(R.string.DrGramUpdateNoRelease), Toast.LENGTH_LONG).show();
                    return;
                }
                if (!release.hasApk) {
                    Toast.makeText(activity, LocaleController.getString(R.string.DrGramUpdateNoApk), Toast.LENGTH_LONG).show();
                    return;
                }
                String installedVersion = getInstalledVersion(activity);
                if (compareVersions(release.tag, installedVersion) <= 0) {
                    Toast.makeText(activity, LocaleController.getString(R.string.DrGramUpdateUpToDate), Toast.LENGTH_SHORT).show();
                    return;
                }
                showUpdateDialog(activity, release, installedVersion);
                activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().putString("notified_tag", release.tag).apply();
            });
        }, "DoctorGram-Manual-Update-Check");
        thread.setDaemon(true);
        thread.start();
    }

    public static void check(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || ApplicationLoader.isStandaloneBuild()) return;
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - preferences.getLong("last_check", 0L) < CHECK_INTERVAL) return;
        preferences.edit().putLong("last_check", now).apply();

        WeakReference<Activity> activityReference = new WeakReference<>(activity);
        Thread thread = new Thread(() -> {
            ReleaseInfo release = fetchLatestRelease();
            if (release == null) return;
            AndroidUtilities.runOnUIThread(() -> {
                Activity target = activityReference.get();
                if (target == null || target.isFinishing() || target.isDestroyed()) return;
                if (!target.hasWindowFocus()) {
                    target.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().remove("last_check").apply();
                    return;
                }
                SharedPreferences prefs = target.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
                if (release.tag.equals(prefs.getString("notified_tag", ""))) return;
                String installedVersion = getInstalledVersion(target);
                if (!release.hasApk || compareVersions(release.tag, installedVersion) <= 0) return;
                showUpdateDialog(target, release, installedVersion);
                prefs.edit().putString("notified_tag", release.tag).apply();
            });
        }, "DoctorGram-Release-Check");
        thread.setDaemon(true);
        thread.start();
    }

    private static ReleaseInfo fetchLatestRelease() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(7000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "DoctorGram-Android");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            StringBuilder body = new StringBuilder();
            try (InputStream input = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            JSONObject json = new JSONObject(body.toString());
            if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null;
            String tag = json.optString("tag_name", "");
            String releaseUrl = json.optString("html_url", "");
            if (TextUtils.isEmpty(tag) || TextUtils.isEmpty(releaseUrl)) return null;
            String downloadUrl = findApkAsset(json.optJSONArray("assets"));
            boolean hasApk = !TextUtils.isEmpty(downloadUrl);
            if (!hasApk) downloadUrl = releaseUrl;
            String changelog = json.optString("body", "");
            if (changelog.length() > 1400) changelog = changelog.substring(0, 1400).trim() + "…";
            return new ReleaseInfo(tag, downloadUrl, changelog, hasApk);
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String findApkAsset(JSONArray assets) {
        if (assets == null) return null;
        String fallback = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "").toLowerCase();
            String url = asset.optString("browser_download_url", "");
            if (!name.endsWith(".apk") || TextUtils.isEmpty(url)) continue;
            if (name.contains("standalone") || name.contains(".web") || name.contains("beta")) continue;
            if (name.contains("doctorgram")) return url;
            if (fallback == null) fallback = url;
        }
        return fallback;
    }

    private static String getInstalledVersion(Activity activity) {
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            return info.versionName == null ? "0" : info.versionName;
        } catch (Exception e) {
            FileLog.e(e);
            return "0";
        }
    }

    private static int compareVersions(String first, String second) {
        String[] a = first == null ? new String[0] : first.replaceFirst("^[vV]", "").split("[^0-9]+");
        String[] b = second == null ? new String[0] : second.replaceFirst("^[vV]", "").split("[^0-9]+");
        int count = Math.max(a.length, b.length);
        boolean hasNumber = false;
        for (int i = 0; i < count; i++) {
            long va = i < a.length && !a[i].isEmpty() ? parseLong(a[i]) : 0L;
            long vb = i < b.length && !b[i].isEmpty() ? parseLong(b[i]) : 0L;
            hasNumber |= i < a.length && !a[i].isEmpty();
            if (va > vb) return 1;
            if (va < vb) return -1;
        }
        return hasNumber ? 0 : -1;
    }

    private static long parseLong(String value) {
        try { return Long.parseLong(value); } catch (Exception ignore) { return 0L; }
    }

    private static void showUpdateDialog(Activity activity, ReleaseInfo release, String installedVersion) {
        String message = LocaleController.formatString(
                R.string.DrGramUpdateMessage, release.tag, installedVersion,
                TextUtils.isEmpty(release.changelog)
                        ? LocaleController.getString(R.string.DrGramUpdateNoChangelog)
                        : release.changelog
        );
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(LocaleController.getString(R.string.DrGramUpdateTitle));
        builder.setMessage(message);
        builder.setPositiveButton(LocaleController.getString(R.string.DrGramUpdateNow),
                (dialog, which) -> Browser.openUrl(activity, release.downloadUrl));
        builder.setNegativeButton(LocaleController.getString(R.string.DrGramUpdateLater), null);
        builder.show();
    }

    private static final class ReleaseInfo {
        final String tag;
        final String downloadUrl;
        final String changelog;
        final boolean hasApk;
        ReleaseInfo(String tag, String downloadUrl, String changelog, boolean hasApk) {
            this.tag = tag;
            this.downloadUrl = downloadUrl;
            this.changelog = changelog;
            this.hasApk = hasApk;
        }
    }
}
