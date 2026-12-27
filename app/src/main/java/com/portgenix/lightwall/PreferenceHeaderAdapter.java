package com.portgenix.lightwall;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class PreferenceHeaderAdapter extends RecyclerView.Adapter<PreferenceHeaderAdapter.ViewHolder> {
    
    private final List<PreferenceHeader> headers;
    private final OnHeaderClickListener listener;
    
    public interface OnHeaderClickListener {
        void onHeaderClick(PreferenceHeader header);
    }
    
    public PreferenceHeaderAdapter(List<PreferenceHeader> headers, OnHeaderClickListener listener) {
        this.headers = headers;
        this.listener = listener;
    }
    
    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.preference_header_item, parent, false);
        return new ViewHolder(view);
    }
    
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PreferenceHeader header = headers.get(position);
        holder.title.setText(header.title);
        holder.summary.setText(header.summary);
        holder.icon.setImageResource(header.iconResId);
        holder.itemView.setOnClickListener(v -> listener.onHeaderClick(header));
    }
    
    @Override
    public int getItemCount() {
        return headers.size();
    }
    
    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;
        final TextView summary;
        
        ViewHolder(View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.header_icon);
            title = itemView.findViewById(R.id.header_title);
            summary = itemView.findViewById(R.id.header_summary);
        }
    }
}
