import com.drdisagree.diskgram.core.crypto.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

// Writes only synthetic data in a temporary directory provided by the interoperability test.
class CatalogFixture {
    public static void main(String[] args) throws Exception {
        var dir = Path.of(args[0]);
        var codec = new StreamCrypto();
        var backup = new KeyBackupCodec(new PassphraseKdf(), codec);
        var key = new byte[32];
        new SecureRandom().nextBytes(key);
        Files.write(dir.resolve("key"), backup.encode(key, "test-ação".toCharArray(), "demo"));
        String json = "{\"id\":\"demo\",\"p\":\"Fotos\",\"n\":\"teste.jpg\",\"s\":1100000,\"e\":true}";
        Files.write(dir.resolve("manifest"), codec.encryptBytes(key, json.getBytes(StandardCharsets.UTF_8)));
        var data = new byte[1100000];
        for (int i=0;i<data.length;i++) data[i]=(byte)i;
        try (var out=Files.newOutputStream(dir.resolve("file"))) {
            codec.encryptStream(key,new ByteArrayInputStream(data),out);
        }
    }
}
