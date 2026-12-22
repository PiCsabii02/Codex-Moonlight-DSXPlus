package com.limelight.preferences;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.preference.Preference;
import android.provider.Settings;
import android.provider.MediaStore;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Checks the public GitHub release feed and hands verified APKs to Android's installer. */
public class UpdateCheckerPreference extends Preference {
    private static final String RELEASE_API =
            "https://api.github.com/repos/PiCsabii02/Codex-Moonlight-DSXPlus/releases/latest";
    private static final String APK_ASSET_NAME = "app-nonRoot-debug.apk";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .callTimeout(java.time.Duration.ofMinutes(5))
            .build();

    public UpdateCheckerPreference(Context context, android.util.AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onClick() {
        super.onClick();
        startUpdateCheck();
    }

    public void startUpdateCheck() {
        setEnabled(false);
        setSummary("Checking the public GitHub release feed…");
        new Thread(this::checkForUpdate, "MoonlightUpdateCheck").start();
    }

    private void checkForUpdate() {
        try {
            Request request = new Request.Builder()
                    .url(RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Moonlight-DSXPlus-Updater")
                    .build();

            JSONObject release;
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    throw new Exception("GitHub returned HTTP " + response.code());
                }
                release = new JSONObject(response.body().string());
            }

            String tag = release.optString("tag_name", "");
            PackageInfo installed = getContext().getPackageManager()
                    .getPackageInfo(getContext().getPackageName(), 0);
            if (!isNewerVersion(tag, installed.versionName)) {
                postMessage("You're up to date", "Installed version: " + installed.versionName);
                return;
            }

            JSONObject apkAsset = findApkAsset(release.optJSONArray("assets"));
            if (apkAsset == null) {
                throw new Exception("The latest release does not contain " + APK_ASSET_NAME);
            }

            String downloadUrl = apkAsset.optString("browser_download_url", "");
            String digest = apkAsset.optString("digest", "");
            if (downloadUrl.isEmpty() || !digest.startsWith("sha256:")) {
                throw new Exception("The release APK is missing its download URL or SHA-256 digest");
            }

            String notes = release.optString("body", "").trim();
            mainHandler.post(() -> {
                setSummary("Update available: " + tag);
                setEnabled(true);
                new AlertDialog.Builder(getContext())
                        .setTitle("Moonlight DSX+ " + tag + " is available")
                        .setMessage(notes.isEmpty() ? "Download and install this update?" : notes)
                        .setPositiveButton("Download and install", (dialog, which) -> downloadUpdate(downloadUrl, digest.substring(7), tag, true))
                        .setNeutralButton("Download only", (dialog, which) -> downloadUpdate(downloadUrl, digest.substring(7), tag, false))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        } catch (Exception e) {
            postMessage("Update check failed", e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private JSONObject findApkAsset(JSONArray assets) {
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset != null && APK_ASSET_NAME.equals(asset.optString("name"))) return asset;
        }
        return null;
    }

    private boolean isNewerVersion(String latest, String installed) throws Exception {
        int[] latestParts = parseVersion(latest);
        int[] installedParts = parseVersion(installed);
        int length = Math.max(latestParts.length, installedParts.length);
        for (int i = 0; i < length; i++) {
            int latestPart = i < latestParts.length ? latestParts[i] : 0;
            int installedPart = i < installedParts.length ? installedParts[i] : 0;
            if (latestPart != installedPart) return latestPart > installedPart;
        }
        return false;
    }

    private int[] parseVersion(String value) throws Exception {
        String normalized = value == null ? "" : value.replaceFirst("^[vV]", "");
        if (!normalized.matches("\\d+(\\.\\d+)*")) {
            throw new Exception("Unsupported release version: " + value);
        }
        String[] parts = normalized.split("\\.");
        int[] parsed = new int[parts.length];
        for (int i = 0; i < parts.length; i++) parsed[i] = Integer.parseInt(parts[i]);
        return parsed;
    }

    private void downloadUpdate(String url, String expectedSha256, String tag, boolean install) {
        if (install && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !getContext().getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(getContext())
                    .setTitle("Allow Moonlight DSX+ updates")
                    .setMessage("Android requires permission for this app to request APK installation. Allow it in Android settings, return here, and tap this item again. You will still approve the update in Android's installer.")
                    .setPositiveButton("Open Android settings", (dialog, which) -> {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getContext().getPackageName()));
                        getContext().startActivity(intent);
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }

        setEnabled(false);
        setSummary("Downloading and verifying " + tag + "…");
        new Thread(() -> {
            File apkFile = null;
            try {
                File updateDir = new File(getContext().getCacheDir(), "updates");
                if (!updateDir.isDirectory() && !updateDir.mkdirs()) {
                    throw new Exception("Could not create the update cache directory");
                }
                apkFile = new File(updateDir, "moonlight-dsxplus-update.apk");

                Request request = new Request.Builder().url(url)
                        .header("User-Agent", "Moonlight-DSXPlus-Updater").build();
                try (Response response = httpClient.newCall(request).execute()) {
                    if (!response.isSuccessful() || response.body() == null) {
                        throw new Exception("APK download failed: HTTP " + response.code());
                    }
                    try (InputStream input = response.body().byteStream();
                         FileOutputStream output = new FileOutputStream(apkFile)) {
                        byte[] buffer = new byte[64 * 1024];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    }
                }

                String actualSha256 = sha256(apkFile);
                if (!actualSha256.equalsIgnoreCase(expectedSha256)) {
                    throw new Exception("The downloaded APK's SHA-256 digest does not match the GitHub release metadata");
                }
                if (install) {
                    verifyPackageAndSigner(apkFile);
                    startPackageInstaller(apkFile);
                    mainHandler.post(() -> {
                        setSummary("Android's installer is waiting for your confirmation.");
                        setEnabled(true);
                    });
                } else {
                    verifyPackageAndVersion(apkFile);
                    saveToDownloads(apkFile, tag);
                    apkFile.delete();
                    mainHandler.post(() -> {
                        setSummary("Downloaded " + tag + " to Downloads.");
                        setEnabled(true);
                        Toast.makeText(getContext(), "APK saved to Downloads", Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                if (apkFile != null) apkFile.delete();
                postMessage(install ? "Update install failed" : "Update download failed", e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }, "MoonlightUpdateDownload").start();
    }

    private void verifyPackageAndSigner(File apkFile) throws Exception {
        PackageManager packageManager = getContext().getPackageManager();
        PackageInfo installed;
        PackageInfo downloaded;
        int signingFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        installed = packageManager.getPackageInfo(getContext().getPackageName(), signingFlags);
        downloaded = packageManager.getPackageArchiveInfo(apkFile.getAbsolutePath(), signingFlags);
        if (downloaded == null || !getContext().getPackageName().equals(downloaded.packageName)) {
            throw new Exception("The downloaded APK is not this Moonlight DSX+ app");
        }

        long installedVersion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? installed.getLongVersionCode() : installed.versionCode;
        long downloadedVersion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? downloaded.getLongVersionCode() : downloaded.versionCode;
        if (downloadedVersion <= installedVersion) {
            throw new Exception("The downloaded APK is not newer than the installed app");
        }

        Signature[] installedSigners;
        Signature[] downloadedSigners;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (installed.signingInfo == null || downloaded.signingInfo == null) {
                throw new Exception("The APK signing information is missing");
            }
            installedSigners = installed.signingInfo.getApkContentsSigners();
            downloadedSigners = downloaded.signingInfo.getApkContentsSigners();
        } else {
            installedSigners = installed.signatures;
            downloadedSigners = downloaded.signatures;
        }
        if (installedSigners == null || downloadedSigners == null || !Arrays.equals(installedSigners, downloadedSigners)) {
            throw new Exception("The APK signing certificate does not match the installed app");
        }
    }

    private void verifyPackageAndVersion(File apkFile) throws Exception {
        PackageManager packageManager = getContext().getPackageManager();
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = packageManager.getPackageInfo(getContext().getPackageName(), flags);
        PackageInfo downloaded = packageManager.getPackageArchiveInfo(apkFile.getAbsolutePath(), flags);
        if (downloaded == null || !getContext().getPackageName().equals(downloaded.packageName)) {
            throw new Exception("The downloaded APK is not this Moonlight DSX+ app");
        }
        long installedVersion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? installed.getLongVersionCode() : installed.versionCode;
        long downloadedVersion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? downloaded.getLongVersionCode() : downloaded.versionCode;
        if (downloadedVersion <= installedVersion) throw new Exception("The downloaded APK is not newer than the installed app");
    }

    private Uri saveToDownloads(File apkFile, String tag) throws Exception {
        String fileName = "Moonlight-DSXPlus-" + tag + ".apk";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContext().getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("Could not create the APK in Downloads");
            try (InputStream input = new FileInputStream(apkFile);
                 OutputStream output = getContext().getContentResolver().openOutputStream(uri, "w")) {
                if (output == null) throw new Exception("Could not open the APK in Downloads");
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            } catch (Exception e) {
                getContext().getContentResolver().delete(uri, null, null);
                throw e;
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Downloads.IS_PENDING, 0);
            getContext().getContentResolver().update(uri, ready, null, null);
            return uri;
        }
        File downloads = getContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (downloads == null || (!downloads.isDirectory() && !downloads.mkdirs())) throw new Exception("Could not access the app Downloads folder");
        File destination = new File(downloads, fileName);
        try (InputStream input = new FileInputStream(apkFile); OutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        }
        return Uri.fromFile(destination);
    }
    private void startPackageInstaller(File apkFile) throws Exception {
        PackageInstaller installer = getContext().getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getContext().getPackageName());
        int sessionId = installer.createSession(params);
        try {
            try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                try (FileInputStream input = new FileInputStream(apkFile);
                     OutputStream output = session.openWrite("base.apk", 0, apkFile.length())) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    session.fsync(output);
                }
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent status = PendingIntent.getBroadcast(getContext(), sessionId,
                        new Intent(getContext(), UpdateInstallReceiver.class), flags);
                session.commit(status.getIntentSender());
            }
        } catch (Exception e) {
            installer.abandonSession(sessionId);
            throw e;
        }
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest.digest()) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }

    private void postMessage(String title, String message) {
        mainHandler.post(() -> {
            setEnabled(true);
            setSummary(message);
            new AlertDialog.Builder(getContext()).setTitle(title).setMessage(message)
                    .setPositiveButton(android.R.string.ok, null).show();
        });
    }
}