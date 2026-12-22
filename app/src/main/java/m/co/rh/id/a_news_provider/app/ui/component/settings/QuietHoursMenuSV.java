package m.co.rh.id.a_news_provider.app.ui.component.settings;

import android.app.Activity;
import android.content.Context;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.Calendar;

import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.app.util.UiUtils;
import m.co.rh.id.a_news_provider.base.provider.component.AppSharedPreferences;
import m.co.rh.id.anavigator.StatefulView;
import m.co.rh.id.anavigator.annotation.NavInject;
import m.co.rh.id.anavigator.component.INavigator;
import m.co.rh.id.anavigator.extension.dialog.ui.NavExtDialogConfig;
import m.co.rh.id.aprovider.Provider;

/**
 * Settings row for notification quiet hours (issue #52): an enable switch plus
 * two tappable start/end rows, each opening the a-navigator-extension-dialog
 * time picker through its {@link NavExtDialogConfig} route (the dialog classes
 * themselves are package-private, so the app launches them by route name - the
 * same pattern as the ConfirmSVDialog use in RssItemDetailPage). Toggling only
 * writes the preference: AppNotificationHandler evaluates the window at post
 * time, so the very next sync batch already honors the new state. Times are
 * stored as minutes-of-day ints (converted at this UI boundary) and displayed
 * with the system time format (12/24h follows the device setting, which is
 * also passed to the picker).
 */
public class QuietHoursMenuSV extends StatefulView<Activity> implements View.OnClickListener, CompoundButton.OnCheckedChangeListener {

    @NavInject
    private transient Provider mProvider;
    @NavInject
    private transient INavigator mNavigator;
    private transient AppSharedPreferences mAppSharedPreferences;
    private transient NavExtDialogConfig mNavExtDialogConfig;

    private transient SwitchMaterial mSwitchMaterial;
    private transient TextView mStartTimeText;
    private transient TextView mEndTimeText;

    @Override
    protected View createView(Activity activity, ViewGroup container) {
        View view = activity.getLayoutInflater().inflate(
                R.layout.menu_quiet_hours, container, false);
        mAppSharedPreferences = mProvider.get(AppSharedPreferences.class);
        mNavExtDialogConfig = mProvider.get(NavExtDialogConfig.class);
        mSwitchMaterial = view.findViewById(R.id.switchm_quiet_hours);
        mSwitchMaterial.setChecked(mAppSharedPreferences.isEnableQuietHours());
        // register the listener AFTER setChecked so the programmatic init never fires it
        mSwitchMaterial.setOnCheckedChangeListener(this);
        mStartTimeText = view.findViewById(R.id.text_quiet_hours_start);
        mEndTimeText = view.findViewById(R.id.text_quiet_hours_end);
        mStartTimeText.setText(formatMinuteOfDay(activity,
                mAppSharedPreferences.getQuietHoursStartMinutes()));
        mEndTimeText.setText(formatMinuteOfDay(activity,
                mAppSharedPreferences.getQuietHoursEndMinutes()));
        View containerMenu = view.findViewById(R.id.container_menu);
        containerMenu.setOnClickListener(this);
        View containerStart = view.findViewById(R.id.container_quiet_hours_start);
        containerStart.setOnClickListener(this);
        View containerEnd = view.findViewById(R.id.container_quiet_hours_end);
        containerEnd.setOnClickListener(this);
        return view;
    }

    @Override
    public void dispose(Activity activity) {
        super.dispose(activity);
        mProvider = null;
        mNavigator = null;
        mAppSharedPreferences = null;
        mNavExtDialogConfig = null;
        mSwitchMaterial = null;
        mStartTimeText = null;
        mEndTimeText = null;
    }

    @Override
    public void onClick(View view) {
        int viewId = view.getId();
        if (viewId == R.id.container_menu) {
            mSwitchMaterial.setChecked(!mSwitchMaterial.isChecked());
        } else if (viewId == R.id.container_quiet_hours_start) {
            showStartTimePicker(UiUtils.getActivity(view));
        } else if (viewId == R.id.container_quiet_hours_end) {
            showEndTimePicker(UiUtils.getActivity(view));
        }
    }

    @Override
    public void onCheckedChanged(CompoundButton compoundButton, boolean checked) {
        mAppSharedPreferences.setEnableQuietHours(checked);
    }

    private void showStartTimePicker(Activity activity) {
        int minutesOfDay = mAppSharedPreferences.getQuietHoursStartMinutes();
        mNavigator.push(mNavExtDialogConfig.route_timePickerDialog(),
                mNavExtDialogConfig.args_timePickerDialog(
                        DateFormat.is24HourFormat(activity),
                        minutesOfDay / 60, minutesOfDay % 60),
                (navigator, navRoute, activity1, currentView) -> {
                    Integer hourOfDay =
                            mNavExtDialogConfig.result_timePickerDialog_hourOfDay(navRoute);
                    Integer minute =
                            mNavExtDialogConfig.result_timePickerDialog_minute(navRoute);
                    // null when the dialog was dismissed without OK
                    if (hourOfDay != null && minute != null) {
                        int newMinutesOfDay = hourOfDay * 60 + minute;
                        mAppSharedPreferences.setQuietHoursStartMinutes(newMinutesOfDay);
                        mStartTimeText.setText(formatMinuteOfDay(
                                mStartTimeText.getContext(), newMinutesOfDay));
                    }
                });
    }

    private void showEndTimePicker(Activity activity) {
        int minutesOfDay = mAppSharedPreferences.getQuietHoursEndMinutes();
        mNavigator.push(mNavExtDialogConfig.route_timePickerDialog(),
                mNavExtDialogConfig.args_timePickerDialog(
                        DateFormat.is24HourFormat(activity),
                        minutesOfDay / 60, minutesOfDay % 60),
                (navigator, navRoute, activity1, currentView) -> {
                    Integer hourOfDay =
                            mNavExtDialogConfig.result_timePickerDialog_hourOfDay(navRoute);
                    Integer minute =
                            mNavExtDialogConfig.result_timePickerDialog_minute(navRoute);
                    // null when the dialog was dismissed without OK
                    if (hourOfDay != null && minute != null) {
                        int newMinutesOfDay = hourOfDay * 60 + minute;
                        mAppSharedPreferences.setQuietHoursEndMinutes(newMinutesOfDay);
                        mEndTimeText.setText(formatMinuteOfDay(
                                mEndTimeText.getContext(), newMinutesOfDay));
                    }
                });
    }

    private static CharSequence formatMinuteOfDay(Context context, int minutesOfDay) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, minutesOfDay / 60);
        calendar.set(Calendar.MINUTE, minutesOfDay % 60);
        // getTimeFormat follows the system 12/24-hour setting
        return DateFormat.getTimeFormat(context).format(calendar.getTime());
    }
}
