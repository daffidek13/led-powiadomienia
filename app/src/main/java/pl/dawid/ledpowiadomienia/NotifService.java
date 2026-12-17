package pl.dawid.ledpowiadomienia;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Odbiera powiadomienia z telefonu i przekazuje je na wyświetlacz. */
public class NotifService extends NotificationListenerService {

    private final Map<String, Long> recent = new HashMap<>();

    @Override
    public void onListenerConnected() {
        AppLog.i("Nasłuch powiadomień aktywny.");
        Dashboard.get(this).start();
    }

    @Override
    public void onListenerDisconnected() {
        Dashboard.get(this).stop();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Exception e) {
            AppLog.i("Błąd powiadomienia: " + e);
        }
    }

    private void handle(StatusBarNotification sbn) {
        Prefs prefs = new Prefs(this);
        if (!prefs.enabled() || !prefs.notifications()) return;

        String pkg = sbn.getPackageName();
        Notification n = sbn.getNotification();
        if (pkg.equals(getPackageName()) || pkg.equals("android") || pkg.equals("com.android.systemui")) return;
        if (sbn.isOngoing()) return;                                      // muzyka, nawigacja, pobieranie
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;      // "3 nowe wiadomości"
        if (Notification.CATEGORY_PROGRESS.equals(n.category)
                || Notification.CATEGORY_SERVICE.equals(n.category)
                || Notification.CATEGORY_TRANSPORT.equals(n.category)) return;

        Set<String> allowed = prefs.allowedApps();
        if (!allowed.isEmpty() && !allowed.contains(pkg)) return;

        Bundle ex = n.extras;
        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        if (title.isEmpty() && text.isEmpty()) return;

        // Te same powiadomienia są często odświeżane – nie pokazujemy duplikatów.
        String sig = pkg + "|" + title + "|" + text;
        long now = System.currentTimeMillis();
        Long last = recent.get(sig);
        if (last != null && now - last < 60_000) return;
        recent.put(sig, now);
        if (recent.size() > 100) recent.clear();

        String label = appLabel(pkg) + ": ";
        String body;
        if (prefs.showContent()) {
            body = title.isEmpty() ? text : (text.isEmpty() ? title : title + " – " + text);
        } else {
            body = title.isEmpty() ? "nowe powiadomienie" : title;
        }
        body = body.replace('\n', ' ').trim();
        if (body.length() > 160) body = body.substring(0, 160) + "…";

        LedClient.get(this).showMessage(label, AppColors.forPackage(pkg), body);
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
