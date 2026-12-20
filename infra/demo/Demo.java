import java.nio.file.*;
import java.security.SecureRandom;
import java.sql.*;
import java.util.Base64;
import org.springframework.security.crypto.bcrypt.BCrypt;

// Built only by compose.demo.yml. No configurable destination or production classpath hook.
public class Demo {
    private static Path path(String key) { return Path.of("/keys", key); }
    private static String read(String key) throws Exception { return Files.readString(path(key)); }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "init" -> {
                var random = new SecureRandom();
                for (String key : new String[]{"root", "database", "cache", "jwt", "login"}) {
                    if (Files.exists(path(key))) continue;
                    byte[] bytes = new byte[36];
                    random.nextBytes(bytes);
                    var temp = Files.createTempFile(path("."), key, ".tmp");
                    Files.writeString(temp, Base64.getEncoder().encodeToString(bytes));
                    if (!key.equals("login") && !key.equals("root"))
                        Files.setPosixFilePermissions(temp, java.nio.file.attribute.PosixFilePermissions.fromString("r--r--r--"));
                    Files.move(temp, path(key), StandardCopyOption.ATOMIC_MOVE);
                }
            }
            case "password" -> System.out.println(read("login"));
            case "seed" -> {
                try (Connection db = DriverManager.getConnection(
                        "jdbc:mysql://mysql:3306/drivehub_demo?sslMode=REQUIRED", "visitor", read("database"));
                     Statement sql = db.createStatement()) {
                    db.setAutoCommit(false);
                    sql.execute("SET time_zone = '+00:00'");
                    try (ResultSet rows = sql.executeQuery("SELECT COUNT(*) FROM users")) {
                        rows.next();
                        if (rows.getLong(1) != 0) return;
                    }
                    try (PreparedStatement set = db.prepareStatement("SET @hash = ?")) {
                        set.setString(1, BCrypt.hashpw(read("login"), BCrypt.gensalt(12)));
                        set.execute();
                    }
                    for (String query : Files.readString(Path.of("fixtures.sql")).split(";"))
                        if (!query.isBlank()) sql.execute(query);
                    db.commit();
                }
            }
            default -> throw new IllegalArgumentException("Expected init, password or seed");
        }
    }
}
