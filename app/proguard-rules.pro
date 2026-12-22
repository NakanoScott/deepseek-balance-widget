# Keep app widget providers, job service, receiver, custom views, and JS bridge
-keep public class * extends android.appwidget.AppWidgetProvider
-keep public class * extends android.app.job.JobService
-keep public class * extends android.content.BroadcastReceiver
-keep class com.geek.deepseekbalance.ui.SpendChartView { public <init>(...); }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
