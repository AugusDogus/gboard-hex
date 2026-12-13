package local.gboardhex.updater;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Release {
    private static final Pattern HEADER = Pattern.compile("^Gboard ([0-9.]+-release-arm64-v8a) \\(([0-9]+)\\),");
    // Last signed pilot release, before the public release history began.
    private static final String PILOT = "73ba15ce2e5ae84948100d896cc4753f58ebb70f3cd285086d95a316ecf6cd8d";
    final long code;
    final String version;
    final String published;
    final String sha;
    final long asset;
    final boolean prerelease;

    private Release(long code, String version, String published, String sha, long asset, boolean prerelease) {
        this.code = code;
        this.version = version;
        this.published = published;
        this.sha = sha;
        this.asset = asset;
        this.prerelease = prerelease;
    }

    static Release parse(String tag, String body, String published, String digest, long asset, boolean prerelease) {
        Matcher header = HEADER.matcher(body);
        if (!header.find() || !digest.matches("sha256:[0-9a-f]{64}") || asset <= 0 || published.isEmpty()) return null;
        String code = header.group(2);
        if (!tag.equals("gboard-" + code) && !tag.matches("hex-" + code + "-[0-9a-f]{7,40}")) return null;
        if (code.length() > 10 || code.startsWith("0")) return null;
        return new Release(Long.parseLong(code), header.group(1), published, digest.substring(7), asset, prerelease);
    }

    static Release newest(List<Release> versions) {
        Release best = null;
        for (Release r : versions) {
            if (r.prerelease) continue;
            if (best == null || r.code > best.code ||
                    (r.code == best.code && r.published.compareTo(best.published) > 0)) best = r;
        }
        return best;
    }

    boolean shouldInstall(List<Release> versions, long installedCode, String installedHash) {
        if (prerelease) return false;
        if (code != installedCode) return code > installedCode;
        if (sha.equals(installedHash)) return false;
        if (code == 176125038 && PILOT.equals(installedHash)) return true;
        // Only replace a same-version build if its place in the release history is known.
        for (Release r : versions) {
            if (r.code == code && r.sha.equals(installedHash) && published.compareTo(r.published) > 0) return true;
        }
        return false;
    }
}
