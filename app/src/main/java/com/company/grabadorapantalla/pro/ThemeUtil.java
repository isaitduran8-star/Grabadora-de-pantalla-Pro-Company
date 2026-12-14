package com.company.grabadorapantalla.pro;

import android.app.Activity;

final class ThemeUtil {
    private ThemeUtil(){}
    static void apply(Activity activity){
        boolean dark=activity.getSharedPreferences("recorder_settings",Activity.MODE_PRIVATE).getBoolean("dark_theme",false);
        activity.setTheme(dark?R.style.AppThemeDark:R.style.AppTheme);
    }
}
