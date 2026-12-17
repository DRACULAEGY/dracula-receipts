package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;

/**
 * One transaction as an image he can send a customer: the amount, the wallet, the
 * operation number, the date, and the app's name on it.
 *
 * The image goes to the share sheet and he picks where. Nothing is sent from here.
 */
public final class ReceiptShare {

    private static final int W = 1080;
    private static final int H = 1240;

    private ReceiptShare() {
    }

    public static void share(Activity activity, Ledger.Row row) {
        try {
            Bitmap bitmap = render(activity, row);
            File dir = new File(activity.getCacheDir(), "receipts");
            if (!dir.isDirectory()) {
                dir.mkdirs();
            }
            File file = new File(dir, "receipt-" + row.item.at + ".png");
            FileOutputStream out = new FileOutputStream(file);
            try {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
            Uri uri = FileProvider.getUriForFile(activity,
                    activity.getPackageName() + ".fileprovider", file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(send,
                    activity.getString(R.string.share_receipt)));
        } catch (Exception e) {
            Toast.makeText(activity, activity.getString(R.string.share_failed),
                    Toast.LENGTH_SHORT).show();
        }
    }

    public static Bitmap render(Activity activity, Ledger.Row row) {
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Ui.SCREEN);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Ui.CARD);
        canvas.drawRoundRect(new RectF(48f, 48f, W - 48f, H - 48f), 44f, 44f, paint);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setColor(Ui.VIOLET);
        text.setTextSize(58f);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(activity.getString(R.string.app_name), W / 2f, 196f, text);

        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        text.setColor(Ui.TEXT_MUTED);
        text.setTextSize(34f);
        canvas.drawText(activity.getString(R.string.receipt_image_subtitle), W / 2f, 252f, text);

        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setColor(Ui.TEXT);
        text.setTextSize(86f);
        canvas.drawText(row.item.amountLabel(activity), W / 2f, 404f, text);

        paint.setColor(Ui.CARD_LINE);
        canvas.drawRect(120f, 476f, W - 120f, 480f, paint);

        line(canvas, 566f, activity.getString(R.string.card_wallet), row.item.walletLabel(activity));
        line(canvas, 666f, activity.getString(R.string.card_reference), row.item.referenceLabel(activity));
        line(canvas, 766f, activity.getString(R.string.card_date), row.item.dateLabel());

        paint.setColor(Ui.CARD_LINE);
        canvas.drawRect(120f, 856f, W - 120f, 860f, paint);

        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        text.setColor(Ui.TEXT_FAINT);
        text.setTextSize(30f);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(activity.getString(R.string.receipt_image_footer), W / 2f, H - 140f, text);
        return bitmap;
    }

    private static void line(Canvas canvas, float y, String label, String value) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(38f);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        paint.setColor(Ui.TEXT_MUTED);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(label, W - 130f, y, paint);
        paint.setColor(Ui.TEXT);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(value, 130f, y, paint);
    }
}
