package com.photomagic;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.Segmentation;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;
import java.io.*;
import java.nio.ByteBuffer;

public class Main extends Activity {
  WebView w;
  ValueCallback<Uri[]> pick;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    w = new WebView(this);
    w.getSettings().setJavaScriptEnabled(true);
    w.getSettings().setDomStorageEnabled(true);
    w.addJavascriptInterface(this, "A");
    w.setWebChromeClient(new WebChromeClient() {
      public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (pick != null) pick.onReceiveValue(null);
        pick = cb;
        startActivityForResult(p.createIntent(), 1);
        return true;
      }
    });
    setContentView(w);
    w.loadUrl("file:///android_asset/index.html");
  }

  protected void onActivityResult(int req, int res, Intent d) {
    if (pick == null) return;
    pick.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, d));
    pick = null;
  }

  public void onBackPressed() {
    w.evaluateJavascript("back()", r -> { if (!"true".equals(r)) finish(); });
  }

  void js(String s) { w.post(() -> w.evaluateJavascript(s, null)); }

  @JavascriptInterface
  public void save(String data, boolean share) {
    try {
      ContentValues v = new ContentValues();
      v.put(MediaStore.Images.Media.DISPLAY_NAME, "PhotoMagic_" + System.currentTimeMillis() + ".jpg");
      v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
      v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhotoMagic");
      Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
      try (OutputStream o = getContentResolver().openOutputStream(u)) {
        o.write(Base64.decode(data, Base64.DEFAULT));
      }
      js("saved('" + u + "')");
      if (share) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share"));
      }
    } catch (Exception e) { js("toast('Save failed. Check phone storage.')"); }
  }

  @JavascriptInterface
  public void open(String u) {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), "image/jpeg")
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    } catch (Exception e) { js("toast('Photo not found')"); }
  }

  @JavascriptInterface
  public void cutout(String data) {
    byte[] in = Base64.decode(data, Base64.DEFAULT);
    Bitmap bmp = BitmapFactory.decodeByteArray(in, 0, in.length);
    Segmentation.getClient(new SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
      .process(InputImage.fromBitmap(bmp, 0))
      .addOnSuccessListener(m -> {
        ByteBuffer buf = m.getBuffer();
        int[] px = new int[m.getWidth() * m.getHeight()];
        for (int i = 0; i < px.length; i++) px[i] = ((int) (buf.getFloat() * 255)) << 24;
        Bitmap out = Bitmap.createBitmap(px, m.getWidth(), m.getHeight(), Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.PNG, 100, o);
        js("masked('data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP) + "')");
      })
      .addOnFailureListener(e -> js("toast('Background removal failed. Try again.')"));
  }
}
