package local.gboardhex.updater;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class GitHub {
    private static final String API = "https://api.github.com/repos/AugusDogus/gboard-hex/releases";

    private HttpsURLConnection open(URL url, String accept) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(45000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", accept);
        connection.setRequestProperty("User-Agent", "GboardHexUpdater/1");
        return connection;
    }

    private static void check(HttpsURLConnection request) throws IOException {
        int status = request.getResponseCode();
        if (status == 200) return;
        throw new UpdateError("GitHub returned HTTP " + status + ". Try again later.");
    }

    List<Release> releases() throws IOException, JSONException {
        HttpsURLConnection request = open(new URL(API + "?per_page=100"), "application/vnd.github+json");
        List<Release> versions = new ArrayList<>();
        try {
            check(request);
            try (InputStream in = request.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                // Run in the keyboard process. Bound the response even when no length is supplied.
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new UpdateError("Check paused.");
                    if (data.size() + n > 4 * 1024 * 1024) throw new UpdateError("GitHub release list is too large.");
                    data.write(buffer, 0, n);
                }
                JSONArray items = new JSONArray(data.toString(StandardCharsets.UTF_8.name()));
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    if (item.getBoolean("draft")) continue;
                    JSONArray assets = item.getJSONArray("assets");
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject asset = assets.getJSONObject(j);
                        if (!"gboard-hex.apk".equals(asset.getString("name"))) continue;
                        Release release = Release.parse(item.getString("tag_name"), item.optString("body"),
                                item.getString("published_at"), asset.optString("digest"),
                                asset.getLong("id"), item.getBoolean("prerelease"));
                        if (release != null) versions.add(release);
                    }
                }
            }
        } finally {
            request.disconnect();
        }
        return versions;
    }

    void download(Release release, File apk) throws IOException {
        HttpsURLConnection request = open(new URL(API + "/assets/" + release.asset), "application/octet-stream");
        try {
            if (request.getResponseCode() == 302) {
                URL target = new URL(request.getHeaderField("Location"));
                if (!target.getProtocol().equals("https") || !target.getHost().equals("release-assets.githubusercontent.com"))
                    throw new UpdateError("Unexpected GitHub release host. Download refused.");
                request.disconnect();
                request = open(target, "application/octet-stream");
            }
            check(request);
            try (InputStream in = request.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                byte[] buffer = new byte[65536];
                long total = 0;
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new UpdateError("Download paused.");
                    total += n;
                    if (total > 256L * 1024 * 1024) throw new UpdateError("APK exceeds the download limit.");
                    out.write(buffer, 0, n);
                }
            }
        } finally {
            request.disconnect();
        }
    }
}
