package local.gboardhex.updater;

import java.io.IOException;

/** Only explicit messages are safe to show. Network failures may include signed URLs. */
final class UpdateError extends IOException {
    UpdateError(String message) { super(message); }
    UpdateError(String message, Throwable cause) { super(message, cause); }
}
