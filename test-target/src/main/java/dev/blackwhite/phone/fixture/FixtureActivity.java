package dev.blackwhite.phone.fixture;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Test-only launch destination: no user data, permissions, services, network or storage. */
public final class FixtureActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(40, 40, 40, 40);
        content.setBackgroundColor(Color.BLACK);
        TextView title = new TextView(this);
        title.setText("FOCUS QA TARGET");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        content.addView(title);
        TextView detail = new TextView(this);
        detail.setText("A safe foreground app for focus tests.");
        detail.setTextColor(Color.WHITE);
        detail.setTextSize(18);
        detail.setGravity(Gravity.CENTER);
        content.addView(detail);
        Button finish = new Button(this);
        finish.setText("Finish fixture");
        finish.setAllCaps(false);
        finish.setOnClickListener(view -> finish());
        content.addView(finish);
        setContentView(content);
    }
}
