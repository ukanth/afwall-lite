package com.portgenix.lightwall;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppListAdapter extends BaseAdapter {
    private Context context;
    private List<AppInfo> appList;
    private OnAppPermissionChangeListener listener;
    private PreferencesManager preferencesManager;
    private SharedPreferences sharedPreferences;
    private final ExecutorService iconExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /** Tells the adapter which rows are selected in bulk-selection mode. */
    public interface SelectionChecker {
        boolean isSelected(int position);
    }

    private SelectionChecker selectionChecker;

    public void setSelectionChecker(SelectionChecker checker) {
        this.selectionChecker = checker;
    }

    public AppListAdapter(Context context, List<AppInfo> appList, OnAppPermissionChangeListener listener) {
        this.context = context;
        this.appList = appList;
        this.listener = listener;
        this.preferencesManager = new PreferencesManager(context);
        this.sharedPreferences = context.getSharedPreferences("SwitchStatus", Context.MODE_PRIVATE);
    }

    @Override
    public int getCount() {
        return appList.size();
    }

    @Override
    public Object getItem(int position) {
        return appList.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;

        if (convertView == null) {
            convertView = LayoutInflater.from(context).inflate(R.layout.item_app, parent, false);
            holder = new ViewHolder();
            holder.itemRoot = convertView.findViewById(R.id.item_root);
            holder.appIcon = convertView.findViewById(R.id.app_icon);
            holder.appName = convertView.findViewById(R.id.app_name);
            holder.packageName = convertView.findViewById(R.id.package_name);
            holder.wifiCheckbox = convertView.findViewById(R.id.wifi_checkbox);
            holder.dataCheckbox = convertView.findViewById(R.id.data_checkbox);
            holder.roamCheckbox = convertView.findViewById(R.id.roam_checkbox);
            holder.vpnCheckbox = convertView.findViewById(R.id.vpn_checkbox);
            holder.lanCheckbox = convertView.findViewById(R.id.lan_checkbox);
            holder.lanContainer = convertView.findViewById(R.id.lan_container);
            holder.roamContainer = convertView.findViewById(R.id.roam_container);
            holder.vpnContainer = convertView.findViewById(R.id.vpn_container);
            
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        AppInfo app = appList.get(position);

        // PERF: Async icon loading - don't block UI thread with IPC
        Drawable icon = app.getIcon();
        if (icon != null) {
            holder.appIcon.setImageDrawable(icon);
        } else {
            // Set default icon immediately, load real one async
            holder.appIcon.setImageResource(android.R.drawable.sym_def_app_icon);
            final String pkgName = app.getPackageName();
            final ImageView iconView = holder.appIcon;
            iconExecutor.execute(() -> {
                Drawable loaded = IconCache.getInstance(context).getIcon(pkgName);
                if (loaded != null) {
                    app.setAppIcon(loaded);
                    mainHandler.post(() -> {
                        // Only update if this view still shows the same app
                        Object tag = iconView.getTag();
                        if (pkgName.equals(tag)) {
                            iconView.setImageDrawable(loaded);
                        }
                    });
                }
            });
        }
        holder.appIcon.setTag(app.getPackageName());
        
        // App name always shows clean, without truncation risk from UID
        holder.appName.setText(app.getAppName());

        // Second line: package name(s), with optional UID prefix
        if (holder.packageName != null) {
            boolean showUid = sharedPreferences.getBoolean("show_uid", false);

            String pkgLine;
            if (app.isSharedUid()) {
                // Show all sibling package names joined by " + "
                java.util.List<String> pkgs = app.getSharedPackageNames();
                pkgLine = android.text.TextUtils.join(" + ", pkgs);
            } else {
                pkgLine = app.getPackageName();
            }

            FirewallVpnService service = FirewallVpnService.getInstance();
            TemporaryRules.Rule rule = service == null ? null : service.temporary.get(app.getUid());
            if (rule != null) {
                long left = rule.deadline - android.os.SystemClock.elapsedRealtime();
                String duration = rule.duration.minutes == 0
                        ? context.getResources().getStringArray(R.array.temporary_durations)[rule.duration.ordinal()]
                        : context.getString(R.string.temporary_remaining, Math.max(0, (left + 59999) / 60000));
                holder.packageName.setText(context.getString(R.string.temporary_status,
                        context.getString(rule.allow ? R.string.temporary_allowed : R.string.temporary_blocked), duration));
            } else if (showUid) {
                holder.packageName.setText("UID " + app.getAppId() + "  \u00B7  " + pkgLine);
            } else {
                holder.packageName.setText(pkgLine);
            }
        }

        // Set checkbox states without triggering listeners
        holder.wifiCheckbox.setOnCheckedChangeListener(null);
        holder.dataCheckbox.setOnCheckedChangeListener(null);
        
        holder.wifiCheckbox.setChecked(app.isWifiEnabled());
        holder.dataCheckbox.setChecked(app.isDataEnabled());

        // Set listeners
        holder.wifiCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            app.setWifiEnabled(isChecked);
            if (listener != null) {
                listener.onPermissionChanged(app);
            }
        });

        holder.dataCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            app.setDataEnabled(isChecked);
            if (listener != null) {
                listener.onPermissionChanged(app);
            }
        });

        // Handle optional checkboxes based on settings
        if (holder.roamCheckbox != null && holder.roamContainer != null) {
            if (preferencesManager.isRoamEnabled()) {
                holder.roamContainer.setVisibility(View.VISIBLE);
                
                holder.roamCheckbox.setOnCheckedChangeListener(null);
                holder.roamCheckbox.setChecked(app.isRoamEnabled());
                holder.roamCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    app.setRoamEnabled(isChecked);
                    if (listener != null) {
                        listener.onPermissionChanged(app);
                    }
                });
            } else {
                holder.roamContainer.setVisibility(View.GONE);
            }
        }

        if (holder.vpnCheckbox != null && holder.vpnContainer != null) {
            // VPN checkbox removed for now
            holder.vpnContainer.setVisibility(View.GONE);
        }

        if (holder.lanCheckbox != null && holder.lanContainer != null) {
            if (preferencesManager.isLanEnabled()) {
                holder.lanContainer.setVisibility(View.VISIBLE);
                
                holder.lanCheckbox.setOnCheckedChangeListener(null);
                holder.lanCheckbox.setChecked(app.isLanEnabled());
                holder.lanCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    app.setLanEnabled(isChecked);
                    if (listener != null) {
                        listener.onPermissionChanged(app);
                    }
                });
            } else {
                holder.lanContainer.setVisibility(View.GONE);
            }
        }

        // Row tinting: subtle tint for fully blocked apps (#7); selection tint wins
        if (holder.itemRoot != null && selectionChecker != null && selectionChecker.isSelected(position)) {
            holder.itemRoot.setBackgroundColor(ContextCompat.getColor(context, R.color.row_selected_tint));
        } else if (holder.itemRoot != null) {
            boolean allBlocked = !app.isWifiEnabled() && !app.isDataEnabled()
                    && !app.isLanEnabled() && !app.isRoamEnabled();
            if (allBlocked) {
                holder.itemRoot.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.row_blocked_tint));
            } else {
                holder.itemRoot.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.row_allowed_tint));
            }
        }

        return convertView;
    }

    /** Stops the icon loader thread; call when the owning activity is destroyed. */
    public void shutdown() {
        iconExecutor.shutdownNow();
    }

    static class ViewHolder {
        View itemRoot;
        ImageView appIcon;
        TextView appName;
        TextView packageName;
        CheckBox wifiCheckbox;
        CheckBox dataCheckbox;
        CheckBox roamCheckbox;
        CheckBox vpnCheckbox;
        CheckBox lanCheckbox;
        View lanContainer;
        View roamContainer;
        View vpnContainer;
    }
}
