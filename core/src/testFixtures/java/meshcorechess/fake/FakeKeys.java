package meshcorechess.fake;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Fictional 32-byte public keys for test contacts, derived from the name so every run is the same. */
public final class FakeKeys {

    private FakeKeys() {
    }

    public static byte[] forName(String name) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(("fictional key of " + name).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
