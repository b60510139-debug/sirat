package com.ebad.alrahman;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;

/** فتح اللينكات (زي يوتيوب) في متصفح النظام بدل ما تفضل ميتة جوّه الويب فيو */
public class OpenBridge {
  private final Context ctx;

  public OpenBridge(Context c) { ctx = c; }

  @JavascriptInterface
  public void open(String url) {
    try {
      if (url == null) return;
      String u = url.trim();
      if (!u.startsWith("https://") && !u.startsWith("http://")) return;
      Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      ctx.startActivity(i);
    } catch (Throwable t) { }
  }
}
