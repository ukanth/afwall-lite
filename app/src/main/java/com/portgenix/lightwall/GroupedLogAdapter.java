package com.portgenix.lightwall;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import dao.AppLogSummary;

/**
 * Adapter for grouped log view showing apps with connection counts
 */
public class GroupedLogAdapter extends RecyclerView.Adapter<GroupedLogAdapter.ViewHolder> {

    private final List<AppLogSummary> summaries;
    private final Context context;
    private final OnAppClickListener listener;

    public interface OnAppClickListener {
        void onAppClick(AppLogSummary summary);
    }

    public GroupedLogAdapter(Context context, List<AppLogSummary> summaries, OnAppClickListener listener) {
        this.context = context;
        this.summaries = summaries != null ? summaries : new ArrayList<>();
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_grouped_log, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppLogSummary summary = summaries.get(position);
        
        // Set app name
        String displayName = summary.getAppName();
        if (displayName == null || displayName.isEmpty()) {
            displayName = summary.getPackageName();
        }
        if (displayName == null || displayName.isEmpty()) {
            displayName = context.getString(R.string.uid_label_format, summary.getUid());
        }
        holder.appNameText.setText(displayName);

        // Set app icon
        try {
            Drawable icon = getAppIcon(summary.getPackageName());
            holder.appIcon.setImageDrawable(icon);
        } catch (Exception e) {
            holder.appIcon.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_android));
        }

        // Set blocked count
        long totalConnections = summary.getBlockedCount() + summary.getAllowedCount();
        if (totalConnections > 0) {
            String countText = context.getString(R.string.blocked_count_format, summary.getBlockedCount());
            if (totalConnections > summary.getBlockedCount()) {
                countText = context.getString(R.string.blocked_of_total_format, summary.getBlockedCount(), totalConnections);
            }
            holder.blockedCountText.setText(countText);
            holder.blockedCountText.setVisibility(View.VISIBLE);
        } else {
            holder.blockedCountText.setVisibility(View.GONE);
        }

        // Set last seen time
        String timeStr = formatTime(summary.getLastSeen());
        holder.lastSeenText.setText(timeStr);

        // Set last destination with async hostname resolution
        if (summary.getLastDestination() != null && !summary.getLastDestination().isEmpty()) {
            String rawDest = summary.getLastDestination();
            holder.lastDestText.setText(rawDest);
            holder.lastDestText.setVisibility(View.VISIBLE);
            holder.lastDestText.setTag(rawDest);

            DnsCache.getInstance().resolve(rawDest, hostname -> {
                if (rawDest.equals(holder.lastDestText.getTag())) {
                    if (!hostname.equals(rawDest)) {
                        holder.lastDestText.setText(hostname);
                    }
                }
            });
        } else {
            holder.lastDestText.setVisibility(View.GONE);
        }

        // Set click listener
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAppClick(summary);
            }
        });
    }

    @Override
    public int getItemCount() {
        return summaries.size();
    }

    public void updateData(List<AppLogSummary> newSummaries) {
        summaries.clear();
        if (newSummaries != null) {
            summaries.addAll(newSummaries);
        }
        notifyDataSetChanged();
    }

    private Drawable getAppIcon(String packageName) {
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo appInfo = pm.getApplicationInfo(packageName, 0);
            return pm.getApplicationIcon(appInfo);
        } catch (Exception e) {
            return ContextCompat.getDrawable(context, R.drawable.ic_android);
        }
    }

    private String formatTime(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        if (diff < 60000) { // Less than 1 minute
            return context.getString(R.string.time_just_now);
        } else if (diff < 3600000) { // Less than 1 hour
            long minutes = diff / 60000;
            return context.getString(R.string.time_minutes_ago, (int) minutes);
        } else if (diff < 86400000) { // Less than 1 day
            long hours = diff / 3600000;
            return context.getString(R.string.time_hours_ago, (int) hours);
        } else {
            return DateFormat.format("dd MMM, HH:mm", new Date(timestamp)).toString();
        }
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView appIcon;
        TextView appNameText;
        TextView blockedCountText;
        TextView lastSeenText;
        TextView lastDestText;

        ViewHolder(View itemView) {
            super(itemView);
            appIcon = itemView.findViewById(R.id.app_icon);
            appNameText = itemView.findViewById(R.id.app_name);
            blockedCountText = itemView.findViewById(R.id.blocked_count);
            lastSeenText = itemView.findViewById(R.id.last_seen);
            lastDestText = itemView.findViewById(R.id.last_dest);
        }
    }
}
