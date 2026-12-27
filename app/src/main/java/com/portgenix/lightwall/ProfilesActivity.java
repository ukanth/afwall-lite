package com.portgenix.lightwall;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dao.Profile;

/**
 * Manage profiles: create, rename, duplicate, delete. Switching happens only from the
 * main screen's profile row.
 */
public class ProfilesActivity extends AppCompatActivity {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Row> rows = new ArrayList<>();
    private final Adapter adapter = new Adapter();

    /** A profile with what the list shows about it, computed off the main thread. */
    private static final class Row {
        final Profile profile;
        final int ruleCount;
        final boolean active;
        final boolean isDefault;

        Row(Profile profile, int ruleCount, boolean active, boolean isDefault) {
            this.profile = profile;
            this.ruleCount = ruleCount;
            this.active = active;
            this.isDefault = isDefault;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profiles);

        MaterialToolbar toolbar = findViewById(R.id.profiles_toolbar);
        SystemBarInsets.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        RecyclerView list = findViewById(R.id.profiles_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.addItemDecoration(new DividerItemDecoration(this, DividerItemDecoration.VERTICAL));
        list.setAdapter(adapter);

        findViewById(R.id.profiles_add).setOnClickListener(v -> showNewProfileDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void reload() {
        executor.execute(() -> {
            ProfileManager.ensureDefault(this);
            long activeId = ProfileManager.getActiveId(this);
            List<Row> loaded = new ArrayList<>();
            for (Profile p : ProfileManager.list()) {
                loaded.add(new Row(p, ProfileManager.ruleCount(this, p), p.id == activeId,
                        ProfileManager.isDefault(this, p)));
            }
            runOnUiThread(() -> {
                rows.clear();
                rows.addAll(loaded);
                adapter.notifyDataSetChanged();
            });
        });
    }

    private Row activeRow() {
        for (Row row : rows) if (row.active) return row;
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void showActions(View anchor, Row row) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.profile_rename);
        menu.getMenu().add(0, 2, 1, R.string.profile_duplicate);
        if (!row.isDefault) menu.getMenu().add(0, 3, 2, R.string.profile_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    showNameDialog(R.string.profile_rename, row.profile.name, row.profile.id,
                            R.string.profile_rename,
                            name -> ProfileManager.rename(this, row.profile.id, name));
                    return true;
                case 2:
                    showNameDialog(R.string.profile_duplicate,
                            getString(R.string.profile_copy_name, row.profile.name), -1,
                            R.string.profile_duplicate,
                            name -> ProfileManager.duplicate(this, row.profile.id, name));
                    return true;
                case 3:
                    confirmDelete(row);
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private interface NameAction {
        void run(String name);
    }

    /** Name prompt that stays open until the name is valid; {@code action} runs off the main thread. */
    private void showNameDialog(int title, String initial, long excludeId, int positive, NameAction action) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_new_profile, null);
        // Same layout as "New profile", name field only
        for (int id : new int[]{R.id.profile_start_label, R.id.profile_start_group,
                R.id.profile_mode_label, R.id.profile_mode_group}) {
            view.findViewById(id).setVisibility(View.GONE);
        }
        TextInputLayout layout = view.findViewById(R.id.profile_name_layout);
        TextInputEditText input = view.findViewById(R.id.profile_name_input);
        input.setText(initial);
        input.selectAll();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(positive, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText() != null ? input.getText().toString() : "";
            executor.execute(() -> {
                String error = ProfileManager.validateName(this, name, excludeId);
                if (error == null) action.run(name);
                runOnUiThread(() -> {
                    if (error != null) {
                        layout.setError(error);
                    } else {
                        dialog.dismiss();
                        reload();
                    }
                });
            });
        }));
        dialog.show();
    }

    private void showNewProfileDialog() {
        Row active = activeRow();
        if (active == null) return;
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_new_profile, null);
        TextInputLayout layout = view.findViewById(R.id.profile_name_layout);
        TextInputEditText input = view.findViewById(R.id.profile_name_input);
        ((RadioButton) view.findViewById(R.id.profile_start_copy))
                .setText(getString(R.string.profile_start_copy, active.profile.name));
        boolean activeAllowlist = RulePolicy.isAllowlistMode(this);
        ((RadioGroup) view.findViewById(R.id.profile_mode_group)).check(activeAllowlist
                ? R.id.profile_mode_allowlist : R.id.profile_mode_denylist);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.profile_new)
                .setView(view)
                .setPositiveButton(R.string.profile_create, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText() != null ? input.getText().toString() : "";
            boolean copy = ((RadioGroup) view.findViewById(R.id.profile_start_group))
                    .getCheckedRadioButtonId() == R.id.profile_start_copy;
            boolean allowlist = ((RadioGroup) view.findViewById(R.id.profile_mode_group))
                    .getCheckedRadioButtonId() == R.id.profile_mode_allowlist;
            executor.execute(() -> {
                String error = ProfileManager.validateName(this, name, -1);
                if (error == null) ProfileManager.create(this, name, copy, allowlist);
                runOnUiThread(() -> {
                    if (error != null) {
                        layout.setError(error);
                    } else {
                        dialog.dismiss();
                        reload();
                    }
                });
            });
        }));
        dialog.show();
    }

    private void confirmDelete(Row row) {
        String defaultName = row.profile.name;
        for (Row r : rows) if (r.isDefault) defaultName = r.profile.name;
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.profile_delete_title, row.profile.name))
                .setMessage(row.active
                        ? getString(R.string.profile_delete_active_message, defaultName)
                        : getString(R.string.profile_delete_message))
                .setPositiveButton(R.string.profile_delete, (d, w) -> executor.execute(() -> {
                    ProfileManager.delete(this, row.profile.id);
                    runOnUiThread(this::reload);
                }))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            final ImageView activeMark;
            final TextView name;
            final TextView details;
            final View more;

            Holder(View view) {
                super(view);
                activeMark = view.findViewById(R.id.profile_active_mark);
                name = view.findViewById(R.id.profile_name);
                details = view.findViewById(R.id.profile_details);
                more = view.findViewById(R.id.profile_more);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_profile, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = rows.get(position);
            holder.name.setText(row.profile.name);
            String mode = getString(row.active
                    ? (RulePolicy.isAllowlistMode(ProfilesActivity.this) ? R.string.allowlist : R.string.denylist)
                    : (row.profile.allowlist ? R.string.allowlist : R.string.denylist));
            holder.details.setText(getString(row.active ? R.string.profile_details_active
                    : R.string.profile_details, mode, row.ruleCount));
            holder.activeMark.setVisibility(row.active ? View.VISIBLE : View.INVISIBLE);
            holder.itemView.setOnClickListener(v -> showActions(holder.more, row));
            holder.more.setOnClickListener(v -> showActions(v, row));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }
}
