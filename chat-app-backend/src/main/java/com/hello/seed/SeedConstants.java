package com.hello.seed;

public class SeedConstants {

    // User seeding constants
    public static final String USER_PASSWORD = "$2a$10$bDDVkus07dWTgkNBPxWczupezjEU7p5YlTbwfGTpTOC6UiSqF1GCW"; // 5555
    public static final int USER_COUNT = 1000;

    // Group seeding constants
    public static final int GROUP_COUNT = 100;

    // Database connection details. SEED_DB_URL points the seeders at another database, e.g. the ephemeral E2E stack.
    public static final String DB_URL =
            System.getenv().getOrDefault("SEED_DB_URL", "jdbc:postgresql://localhost:5434/chatdb");
    public static final String DB_USER = "postgres";
    public static final String DB_PASSWORD = "5555";

    private SeedConstants() {
        // Utility class - prevent instantiation
    }
}

