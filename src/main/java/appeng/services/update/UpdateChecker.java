/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved.
 *
 * Applied Energistics 2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Applied Energistics 2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Applied Energistics 2.  If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.services.update;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.CodeSource;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import appeng.core.AEConfig;
import appeng.core.AELog;
import appeng.core.AppEng;
import appeng.util.Platform;

/**
 * Checks the latest published AE2 release without blocking a game or server thread.
 */
public final class UpdateChecker {

    private static final String CLIENT_NOTIFIER_CLASS = "appeng.services.update.ClientUpdateNotifier";
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/Max-Haswell/Applied-Energistics-2/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/Max-Haswell/Applied-Energistics-2/releases";
    private static final Pattern INSTALLED_RELEASE_VERSION =
            Pattern.compile("^rv3-beta-v(\\d+)-GTNH-v(\\d+)$");
    private static final Pattern RELEASE_TAG = Pattern.compile("^v(\\d+)-GTNH-v(\\d+)$");

    private UpdateChecker() {}

    /** Registers the client-only notifier without loading client classes on a dedicated server. */
    public static void register() {
        if (!Platform.isClient()) {
            return;
        }

        try {
            Class.forName(CLIENT_NOTIFIER_CLASS, true, AppEng.class.getClassLoader())
                    .getMethod("register")
                    .invoke(null);
        } catch (final Exception e) {
            AELog.warn(e, "Could not register the AE2 client update notifier.");
        }
    }

    /** Starts one update check after a dedicated server has fully started. */
    public static void checkOnDedicatedServer() {
        checkForUpdates(new UpdateListener() {
            @Override
            public void onUpdateAvailable(final UpdateInfo update) {
                AELog.warn("A newer Applied Energistics 2 release is available: " + update.getTag()
                        + " (installed: " + getInstalledVersion() + "). Download: " + RELEASES_PAGE);
            }
        });
    }

    static void checkForClient(final UpdateListener listener) {
        checkForUpdates(listener);
    }

    static boolean isNewerRelease(final String installedVersion, final String latestTag) {
        final int[] installedNumbers = getReleaseVersion(installedVersion);
        final int[] latestNumbers = getReleaseVersion(latestTag);
        if (installedNumbers == null || latestNumbers == null) {
            return false;
        }

        // The trailing number is our global patch sequence; the upstream baseline breaks ties.
        return latestNumbers[1] > installedNumbers[1]
                || (latestNumbers[1] == installedNumbers[1] && latestNumbers[0] > installedNumbers[0]);
    }

    private static int[] getReleaseVersion(final String version) {
        if (version == null) {
            return null;
        }

        Matcher matcher = INSTALLED_RELEASE_VERSION.matcher(version);
        if (!matcher.matches()) {
            matcher = RELEASE_TAG.matcher(version);
        }
        if (!matcher.matches()) {
            return null;
        }

        try {
            return new int[] { Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)) };
        } catch (final NumberFormatException e) {
            return null;
        }
    }

    private static String getInstalledVersion() {
        final Package modPackage = AppEng.class.getPackage();
        String releaseVersion = modPackage == null ? null : modPackage.getImplementationVersion();
        if (releaseVersion == null || releaseVersion.trim().isEmpty()) {
            releaseVersion = getCodeSourceImplementationVersion();
        }
        if (releaseVersion == null || releaseVersion.trim().isEmpty()) {
            // Development runs do not have the release JAR manifest; unknown formats fail closed.
            return AEConfig.VERSION;
        }
        return releaseVersion;
    }

    private static String getCodeSourceImplementationVersion() {
        try {
            final CodeSource codeSource = AppEng.class.getProtectionDomain().getCodeSource();
            if (codeSource == null || codeSource.getLocation() == null) {
                return null;
            }

            final File sourceFile = new File(codeSource.getLocation().toURI());
            if (!sourceFile.isFile()) {
                return null;
            }

            try (JarFile jarFile = new JarFile(sourceFile)) {
                final Manifest manifest = jarFile.getManifest();
                return manifest == null ? null
                        : manifest.getMainAttributes().getValue(Attributes.Name.IMPLEMENTATION_VERSION);
            }
        } catch (final Exception ignored) {
            return null;
        }
    }

    private static void checkForUpdates(final UpdateListener listener) {
        final Thread updateThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final UpdateInfo latest = fetchLatestRelease();
                    if (isNewerRelease(getInstalledVersion(), latest.getTag())) {
                        listener.onUpdateAvailable(latest);
                    }
                } catch (final Exception e) {
                    AELog.warn("AE2 update check failed: %s", e.getMessage());
                }
            }
        }, "AE2 Update Checker");
        updateThread.setDaemon(true);
        updateThread.setPriority(Thread.MIN_PRIORITY);
        updateThread.start();
    }

    private static UpdateInfo fetchLatestRelease() throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) new URL(LATEST_RELEASE_API).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Applied-Energistics-2-Update-Checker");

        try {
            final int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub returned HTTP " + responseCode);
            }

            final StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                final char[] buffer = new char[2048];
                int count;
                while ((count = reader.read(buffer)) != -1) {
                    response.append(buffer, 0, count);
                }
            }

            final JsonElement parsed = new JsonParser().parse(response.toString());
            if (parsed == null || !parsed.isJsonObject()) {
                throw new IOException("GitHub returned an invalid release response");
            }

            final JsonObject release = parsed.getAsJsonObject();
            final JsonElement tagName = release.get("tag_name");
            if (tagName == null || !tagName.isJsonPrimitive() || !tagName.getAsJsonPrimitive().isString()) {
                throw new IOException("GitHub release response has no valid tag_name");
            }

            final String tag = tagName.getAsString().trim();
            if (tag.isEmpty()) {
                throw new IOException("GitHub release response has an empty tag_name");
            }

            return new UpdateInfo(tag);
        } finally {
            connection.disconnect();
        }
    }

    interface UpdateListener {

        void onUpdateAvailable(UpdateInfo update);
    }

    public static final class UpdateInfo {

        private final String tag;

        private UpdateInfo(final String tag) {
            this.tag = tag;
        }

        public String getTag() {
            return this.tag;
        }
    }
}
