package local.gboardhex.updater;

import java.util.List;

public class ReleaseTest {
    public static void main(String[] args) {
        String old = "a".repeat(64);
        String sha = "b".repeat(64);
        String name = "Gboard 18.8.3.1022711984-release-arm64-v8a (42), patched";
        Release base = Release.parse("gboard-42", name, "2026-12-10", "sha256:" + old, 1, true);
        Release patch = Release.parse("hex-42-fedcba987654", name, "2026-12-13", "sha256:" + sha, 2, false);
        assert Release.parse("gboard-42", name.replace("release", "beta"), "2026-12-13", "sha256:" + sha, 3, false) == null;
        assert Release.parse("gboard-43", name, "2026-12-13", "sha256:" + sha, 3, false) == null;
        assert Release.parse("gboard-42", name, "2026-12-13", "", 3, false) == null;
        assert Release.newest(List.of(base)) == null;
        assert !base.shouldInstall(List.of(base), 41, "");
        assert Release.parse("gboard-0", name.replace("42", "0"), "2026", "sha256:" + sha, 1, false) == null;
        List<Release> all = List.of(patch, base);
        assert Release.newest(all) == patch;
        assert patch.shouldInstall(all, 41, "");
        assert patch.shouldInstall(all, 42, old);
        assert !patch.shouldInstall(all, 43, old);
        assert !patch.shouldInstall(all, 42, sha);
        assert !patch.shouldInstall(all, 42, "unknown");
        Release first = Release.parse("gboard-176125038", name.replace("42", "176125038"),
                "2026-12-14", "sha256:" + sha, 4, false);
        assert first.shouldInstall(List.of(first), 176125038,
                "73ba15ce2e5ae84948100d896cc4753f58ebb70f3cd285086d95a316ecf6cd8d");
        assert !first.shouldInstall(List.of(first), 176125038, old);
        assert !base.shouldInstall(all, 42, sha);
        assert Release.newest(List.of(first, patch)) == first;
        assert Release.parse("gboard-42", name.replace("arm64-v8a", "x86"), "2026", "sha256:" + sha, 1, false) == null;
    }
}
