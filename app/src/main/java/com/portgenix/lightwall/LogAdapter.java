package com.portgenix.lightwall;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import dao.LogEntry;

public class LogAdapter extends RecyclerView.Adapter<LogAdapter.LogViewHolder> {

    private List<LogEntry> logList;
    private final SimpleDateFormat dateFormat;
    private final SimpleDateFormat timeFormat;

    public LogAdapter(List<LogEntry> logList) {
        this.logList = logList;
        this.dateFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        this.timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    }

    @NonNull
    @Override
    public LogViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_log, parent, false);
        return new LogViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LogViewHolder holder, int position) {
        LogEntry log = logList.get(position);
        holder.bind(log);
    }

    @Override
    public int getItemCount() {
        return logList.size();
    }

    public void updateLogs(List<LogEntry> newLogs) {
        this.logList = newLogs;
        notifyDataSetChanged();
    }

    public void clearLogs() {
        logList.clear();
        notifyDataSetChanged();
    }

    class LogViewHolder extends RecyclerView.ViewHolder {
        private final MaterialCardView cardView;
        private final TextView appNameText;
        private final TextView packageNameText;
        private final TextView actionText;
        private final TextView networkTypeText;
        private final TextView protocolText;
        private final TextView destinationText;
        private final TextView timeText;
        private final TextView dateText;
        private final TextView bytesText;

        public LogViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = itemView.findViewById(R.id.log_card_view);
            appNameText = itemView.findViewById(R.id.log_app_name);
            packageNameText = itemView.findViewById(R.id.log_package_name);
            actionText = itemView.findViewById(R.id.log_action);
            networkTypeText = itemView.findViewById(R.id.log_network_type);
            protocolText = itemView.findViewById(R.id.log_protocol);
            destinationText = itemView.findViewById(R.id.log_destination);
            timeText = itemView.findViewById(R.id.log_time);
            dateText = itemView.findViewById(R.id.log_date);
            bytesText = itemView.findViewById(R.id.log_bytes);
        }

        public void bind(LogEntry log) {
            appNameText.setText(log.getAppName());
            packageNameText.setText(log.getPackageName());

            // Set action with color
            actionText.setText(log.getAction());
            if (log.getAction().equals("BLOCKED")) {
                actionText.setTextColor(itemView.getContext().getColor(R.color.log_blocked_text));
                cardView.setStrokeColor(itemView.getContext().getColor(android.R.color.holo_red_light));
                cardView.setStrokeWidth(2);
            } else {
                actionText.setTextColor(itemView.getContext().getColor(android.R.color.holo_green_dark));
                cardView.setStrokeWidth(0);
            }

            networkTypeText.setText(log.getNetworkType());
            protocolText.setText(log.getProtocol());

            // Destination with async hostname resolution
            String destIp = log.getDestinationIp();
            int destPort = log.getDestinationPort();
            String portSuffix = destPort > 0 ? ":" + destPort : "";
            String rawDestination = destIp + portSuffix;
            destinationText.setText(rawDestination);

            // Tag the view so we can verify it hasn't been recycled
            destinationText.setTag(rawDestination);

            if (destIp != null && !destIp.isEmpty()) {
                DnsCache.getInstance().resolve(destIp, hostname -> {
                    // Only update if this view still shows the same log entry
                    if (rawDestination.equals(destinationText.getTag())) {
                        if (!hostname.equals(destIp)) {
                            destinationText.setText(hostname + portSuffix);
                        }
                    }
                });
            }

            Date date = new Date(log.getTimestamp());
            timeText.setText(timeFormat.format(date));
            dateText.setText(dateFormat.format(date));

            if (log.getBytesTransferred() > 0) {
                bytesText.setText(formatBytes(log.getBytesTransferred()));
                bytesText.setVisibility(View.VISIBLE);
            } else {
                bytesText.setVisibility(View.GONE);
            }
        }

        private String formatBytes(long bytes) {
            if (bytes < 1024) return bytes + " B";
            int exp = (int) (Math.log(bytes) / Math.log(1024));
            char pre = "KMGTPE".charAt(exp - 1);
            return String.format(Locale.getDefault(), "%.1f %sB", bytes / Math.pow(1024, exp), pre);
        }
    }
}
