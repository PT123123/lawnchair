/*
 * Copyright (C) 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.widget.util;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Log;
import android.util.Size;
import android.util.SizeF;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.LauncherAppState;
import com.android.launcher3.R;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.Utilities;
import com.android.launcher3.model.WidgetItem;

import java.util.ArrayList;
import java.util.List;

/** A utility class for widget sizes related calculations. */
public final class WidgetSizes {

    private static final String ACTIVITY_WATCH_PACKAGE = "dev.pt123123.awandroid";
    private static final String ACTIVITY_WATCH_FRAGMENTS_PROVIDER =
            "net.activitywatch.android.widget.FragmentsWidgetProvider";
    private static final String SLEEP_WIDGET_PACKAGE = "com.mibandhub.app";
    private static final String SLEEP_WIDGET_PROVIDER =
            "com.mibandhub.app.widget.SleepDetailWidgetProvider";
    private static final String GYMBUDDY_PACKAGE = "com.gymbuddy";
    private static final String GYMBUDDY_HEATMAP_PROVIDER =
            "com.gymbuddy.HeatmapWidgetProvider";
    private static final String OPPO_CLOCK_PACKAGE = "com.coloros.alarmclock";
    private static final String OPPO_DIGITAL_CLOCK_PROVIDER =
            "com.coloros.alarmclock.widget.DigitalAppWidgetProvider";
    private static final String OPPO_WEATHER_PROVIDER =
            "com.coloros.widget.smallweather.OppoWeatherSingle";
    private static final float ACTIVITY_WATCH_CARD_HORIZONTAL_INSET_DP = 2.5f;
    private static final float ACTIVITY_WATCH_CARD_VERTICAL_INSET_DP = 2.5f;
    private static final float ACTIVITY_WATCH_CARD_VERTICAL_OFFSET_DP = 4f;
    private static final int ACTIVITY_WATCH_MIN_CHART_WIDTH_DP = 120;
    private static final int ACTIVITY_WATCH_MIN_CHART_HEIGHT_DP = 128;

    public static boolean isActivityWatchFragmentsWidget(ComponentName provider) {
        return provider != null
                && ACTIVITY_WATCH_PACKAGE.equals(provider.getPackageName())
                && ACTIVITY_WATCH_FRAGMENTS_PROVIDER.equals(provider.getClassName());
    }

    public static boolean usesSquareWidgetCanvas(ComponentName provider) {
        return isActivityWatchFragmentsWidget(provider)
                || (provider != null && SLEEP_WIDGET_PACKAGE.equals(provider.getPackageName())
                        && SLEEP_WIDGET_PROVIDER.equals(provider.getClassName()))
                || (provider != null && GYMBUDDY_PACKAGE.equals(provider.getPackageName())
                        && GYMBUDDY_HEATMAP_PROVIDER.equals(provider.getClassName()));
    }

    public static boolean usesOppoSquareCardInsets(ComponentName provider) {
        return provider != null
                && ((SLEEP_WIDGET_PACKAGE.equals(provider.getPackageName())
                                && SLEEP_WIDGET_PROVIDER.equals(provider.getClassName()))
                        || (GYMBUDDY_PACKAGE.equals(provider.getPackageName())
                                && GYMBUDDY_HEATMAP_PROVIDER.equals(provider.getClassName())));
    }

    public static boolean isOppoHomeClockOrWeatherWidget(ComponentName provider) {
        return provider != null
                && OPPO_CLOCK_PACKAGE.equals(provider.getPackageName())
                && (OPPO_DIGITAL_CLOCK_PROVIDER.equals(provider.getClassName())
                        || OPPO_WEATHER_PROVIDER.equals(provider.getClassName()));
    }

    public static int getOppoSquareCardHorizontalInsetPx(Context context) {
        return Utilities.dpToPx(3f, context);
    }

    public static int getOppoSquareCardVerticalOffsetPx(Context context) {
        return Utilities.dpToPx(17f, context);
    }

    public static int getActivityWatchCardInsetPx(Context context) {
        return Utilities.dpToPx(ACTIVITY_WATCH_CARD_HORIZONTAL_INSET_DP, context);
    }

    public static int getActivityWatchCardVerticalInsetPx(Context context) {
        return Utilities.dpToPx(ACTIVITY_WATCH_CARD_VERTICAL_INSET_DP, context);
    }

    public static int getActivityWatchCardVerticalOffsetPx(Context context) {
        return Utilities.dpToPx(ACTIVITY_WATCH_CARD_VERTICAL_OFFSET_DP, context);
    }

    /**
     * Returns the list of all possible sizes, in dp, for a widget of given spans on this device.
     */
    public static ArrayList<SizeF> getWidgetSizesDp(Context context, int spanX, int spanY) {
        ArrayList<SizeF> sizes = new ArrayList<>(2);
        final float density = context.getResources().getDisplayMetrics().density;

        for (DeviceProfile profile : LauncherAppState.getIDP(context).supportedProfiles) {
            Size widgetSizePx = getWidgetSizePx(profile, spanX, spanY);
            sizes.add(new SizeF(widgetSizePx.getWidth() / density,
                    widgetSizePx.getHeight() / density));
        }
        return sizes;
    }

    /** Returns the size, in pixels, a widget of given spans & {@code profile}. */
    public static Size getWidgetSizePx(DeviceProfile profile, int spanX, int spanY) {
        final int hBorderSpacing = (spanX - 1) * profile.cellLayoutBorderSpacePx.x;
        final int vBorderSpacing = (spanY - 1) * profile.cellLayoutBorderSpacePx.y;

        Point cellSize = profile.getCellSize();
        Rect padding = profile.widgetPadding;

        return new Size(
                (spanX * cellSize.x) + hBorderSpacing - padding.left - padding.right,
                (spanY * cellSize.y) + vBorderSpacing - padding.top - padding.bottom);
    }

    /**
     * Returns the size of a {@link WidgetItem}.
     *
     * <p>This size is used by the widget picker. It should NEVER be shared with app widgets.
     *
     * <p>For sizes shared with app widgets, please refer to
     * {@link #getWidgetSizesDp(Context, int, int)} &
     */
    public static Size getWidgetItemSizePx(Context context, DeviceProfile profile,
            WidgetItem widgetItem) {
        if (widgetItem.isShortcut()) {
            int dimension = profile.getAllAppsProfile().getIconSizePx() + 2 * context.getResources()
                    .getDimensionPixelSize(R.dimen.widget_preview_shortcut_padding);
            return new Size(dimension, dimension);
        }
        return getWidgetSizePx(profile, widgetItem.spanX, widgetItem.spanY);
    }

    /**
     * Updates a given {@code widgetView} with size, {@code spanX}, {@code spanY}.
     *
     * <p>On Android S+, it also updates the given {@code widgetView} with a list of sizes derived
     * from {@code spanX}, {@code spanY} in all supported device profiles.
     */
    public static void updateWidgetSizeRanges(AppWidgetHostView widgetView, Context context,
            int spanX, int spanY) {
        updateWidgetSizeRangesAsync(
                widgetView.getAppWidgetId(), widgetView.getAppWidgetInfo(), context, spanX, spanY);
    }

    /**
     * Updates a given {@code widgetId} with size, {@code spanX}, {@code spanY} asynchronously.
     *
     * <p>On Android S+, it also updates the given {@code widgetView} with a list of sizes derived
     * from {@code spanX}, {@code spanY} in all supported device profiles.
     */
    public static void updateWidgetSizeRangesAsync(int widgetId,
            AppWidgetProviderInfo info, Context context, int spanX, int spanY) {
        if (widgetId <= 0 || info == null) {
            return;
        }

        LauncherComponentProvider.get(context).getWidgetSizeHandler()
                .updateSizeRangesAsync(widgetId, info, spanX, spanY);
    }

    /**
     * Returns the bundle to be used as the default options for a widget with provided size.
     */
    public static Bundle getWidgetSizeOptions(Context context, ComponentName provider, int spanX,
            int spanY) {
        ArrayList<SizeF> paddedSizes;
        if (usesSquareWidgetCanvas(provider) || isOppoHomeClockOrWeatherWidget(provider)) {
            // Use the active profile instead of the union of portrait and landscape profiles.
            // Otherwise these OPPO providers can select layouts for a different screen orientation.
            DeviceProfile profile = LauncherAppState.getIDP(context).getDeviceProfile(context);
            Size size = getWidgetSizePx(profile, spanX, spanY);
            float density = context.getResources().getDisplayMetrics().density;
            paddedSizes = new ArrayList<>(1);
            if (isOppoHomeClockOrWeatherWidget(provider)) {
                // Preserve the native clock/weather widgets' rectangular 3x1 and 2x1 layouts.
                paddedSizes.add(new SizeF(size.getWidth() / density, size.getHeight() / density));
            } else if (isActivityWatchFragmentsWidget(provider)) {
                int insetPx = getActivityWatchCardInsetPx(context);
                float widthDp = (size.getWidth() - 2 * insetPx) / density;
                // ActivityWatch subtracts 20dp from the reported width before rendering its
                // heatmap, then hides the left time labels unless the plot width can fit the
                // tick text and gutter. Keep enough extra width for the complete left tick labels
                // on the five-column phone grid. Its rows also need at least 128dp of render height.
                paddedSizes.add(new SizeF(
                        Math.max(widthDp, ACTIVITY_WATCH_MIN_CHART_WIDTH_DP),
                        Math.max(widthDp, ACTIVITY_WATCH_MIN_CHART_HEIGHT_DP)));
            } else {
                float widthDp = size.getWidth() / density;
                paddedSizes.add(new SizeF(widthDp, widthDp));
            }
        } else {
            paddedSizes = getWidgetSizesDp(context, spanX, spanY);
        }
        if (paddedSizes == null || paddedSizes.isEmpty()) {
            Log.e("LC-WidgetSizes", "Failed to get widget sizes for provider: " + provider);
            return null;
        }

        Rect rect = getMinMaxSizes(paddedSizes);
        int minHeight = rect.top;
        int maxHeight = rect.bottom;
        if (isActivityWatchFragmentsWidget(provider)) {
            // ActivityWatch hides its y-axis tick labels when chart rows fall below 6dp.
            // Keep its render height large enough for the labels while the launcher still
            // lays out the host view as a square card.
            minHeight = Math.max(minHeight, ACTIVITY_WATCH_MIN_CHART_HEIGHT_DP);
            maxHeight = Math.max(maxHeight, minHeight);
        }
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, rect.left);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minHeight);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, rect.right);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxHeight);
        if (Utilities.ATLEAST_S) {
            options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, paddedSizes);
        }
        return options;
    }

    /**
     * Returns the min and max widths and heights given a list of sizes, in dp.
     *
     * @param sizes List of sizes to get the min/max from.
     * @return A rectangle with the left (resp. top) is used for the min width (resp. height) and
     * the right (resp. bottom) for the max. The returned rectangle is set with 0s if the list is
     * empty.
     */
    private static Rect getMinMaxSizes(List<SizeF> sizes) {
        if (sizes.isEmpty()) {
            return new Rect();
        } else {
            SizeF first = sizes.get(0);
            Rect result = new Rect((int) first.getWidth(), (int) first.getHeight(),
                    (int) first.getWidth(), (int) first.getHeight());
            for (int i = 1; i < sizes.size(); i++) {
                result.union((int) sizes.get(i).getWidth(), (int) sizes.get(i).getHeight());
            }
            return result;
        }
    }
}
