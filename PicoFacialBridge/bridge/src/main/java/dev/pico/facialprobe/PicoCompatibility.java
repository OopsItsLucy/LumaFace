package dev.pico.facialprobe;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Read-only, advisory preflight for the same two immutable inputs checked by the Magisk installer.
 * Unknown is never promoted to a positive result.
 */
final class PicoCompatibility {
    static final String[] NAMES = {"libpxreyetrackingservice.so", "libpxreyetracking.phoenix.so"};
    static final String[] ALLOWED = {
        "7d39b99ee36ab13a5f39fefa2cfe6677ccc419b65d07e710831a569678f94a5c",
        "0ce64527abb923b4eb8bb98f9df8b1c3e73ad95a460460f4140157c0a7363ba1"
    };

    /**
     * Return one for a match, zero for an unreadable or oversized file, and minus one for a
     * mismatch. A mismatch wins when combining the two results.
     */
    static int check(File lib, String expected) {
        try (FileInputStream in = new FileInputStream(lib)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[32768];
            long bytes = 0;
            for (int n; (n = in.read(buf)) != -1; ) {
                if ((bytes += n) > 256L * 1024 * 1024) return 0;
                d.update(buf, 0, n);
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte b : d.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            return expected.contentEquals(hex) ? 1 : -1;
        } catch (IOException | SecurityException | NoSuchAlgorithmException e) {
            return 0;
        }
    }

    final int result;
    final int[] details = new int[NAMES.length];

    PicoCompatibility() {
        int ok = 1;
        for (int i = 0; i < 2; ++i) {
            details[i] = check(new File("/system/lib64", NAMES[i]), ALLOWED[i]);
            ok = Math.min(ok, details[i]);
        }
        result = ok;
    }

    String detail(android.content.Context c) {
        StringBuilder text = new StringBuilder(c.getString(R.string.lf_matching)).append("\n\n");
        for (int i = 0; i < 2; ++i) {
            int r = details[i];
            text.append(c.getString(i == 0 ? R.string.lf_service : R.string.lf_tracker))
                    .append("   ·   ")
                    .append(
                            c.getString(
                                    r == 1
                                            ? R.string.lf_match
                                            : r < 0 ? R.string.lf_wrong : R.string.lf_unreadable))
                    .append('\n');
        }
        return text.toString()
                + '\n'
                + c.getString(
                        result > 0
                                ? R.string.lf_both_match
                                : result < 0 ? R.string.lf_wrong_files : R.string.lf_unknown_files)
                + "\n\n"
                + c.getString(R.string.lf_no_root);
    }

    String title(android.content.Context c) {
        return c.getString(
                result > 0
                        ? R.string.lf_good_title
                        : result < 0 ? R.string.lf_bad_title : R.string.lf_unreadable_title);
    }
}
