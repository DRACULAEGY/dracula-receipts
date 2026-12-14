package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// Small on-device log of what the app sent, so the receipt history can be read
// from the app itself. Kept as a plain text file in the app's private storage
// and trimmed to the newest MAX_LINES entries. Logging never throws: a failed
// write must never affect delivery.
public class DeliveryLog {

    private static final String FILE_NAME = "deliveries.log";
    private static final int MAX_LINES = 200;

    public static void append(Context context, String line) {
        if (context == null) {
            return;
        }
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            String stamp = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date());
            StringBuilder content = new StringBuilder();
            if (file.exists() && file.length() < 262144) {
                content.append(readFile(file));
            }
            content.append(stamp).append("  ").append(line).append("\n");

            String[] lines = content.toString().split("\n");
            int start = lines.length > MAX_LINES ? lines.length - MAX_LINES : 0;
            StringBuilder trimmed = new StringBuilder();
            for (int i = start; i < lines.length; i++) {
                trimmed.append(lines[i]).append("\n");
            }

            OutputStreamWriter writer =
                    new OutputStreamWriter(new FileOutputStream(file, false), "UTF-8");
            writer.write(trimmed.toString());
            writer.close();
        } catch (Exception ignored) {
            // Logging is best-effort only.
        }
    }

    public static String read(Context context) {
        if (context == null) {
            return "";
        }
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            if (!file.exists()) {
                return "";
            }
            return readFile(file);
        } catch (Exception e) {
            return "";
        }
    }

    public static void clear(Context context) {
        if (context == null) {
            return;
        }
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            if (file.exists()) {
                file.delete();
            }
        } catch (Exception ignored) {
            // Logging is best-effort only.
        }
    }

    private static String readFile(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = stream.read(chunk)) > 0) {
            buffer.write(chunk, 0, read);
        }
        stream.close();
        return new String(buffer.toByteArray(), "UTF-8");
    }
}
