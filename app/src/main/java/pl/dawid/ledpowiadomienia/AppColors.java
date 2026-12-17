package pl.dawid.ledpowiadomienia;

/** Kolor nazwy aplikacji na wyświetlaczu. */
public final class AppColors {
    private AppColors() {}

    public static int forPackage(String pkg) {
        if (pkg.startsWith("com.whatsapp")) return 0x25D366;
        if (pkg.equals("com.facebook.orca") || pkg.equals("com.facebook.mlite")) return 0x0084FF;
        if (pkg.equals("com.facebook.katana")) return 0x1877F2;
        if (pkg.equals("com.instagram.android")) return 0xE1306C;
        if (pkg.startsWith("org.telegram")) return 0x2AABEE;
        if (pkg.equals("com.google.android.gm")) return 0xEA4335;
        if (pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms")) return 0x4CAF50;
        if (pkg.contains("dialer") || pkg.contains("phone") || pkg.contains("incallui")) return 0x00E676;
        if (pkg.equals("com.discord")) return 0x5865F2;
        if (pkg.equals("com.snapchat.android")) return 0xFFFC00;
        if (pkg.startsWith("com.google.android.youtube")) return 0xFF0000;
        if (pkg.contains("allegro")) return 0xFF5A00;
        if (pkg.contains("xkom") || pkg.contains("x_kom")) return 0x2196F3;
        return 0xFFC107;
    }
}
