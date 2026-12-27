package com.portgenix.lightwall;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;

public class PopupUtils {
    /*
    public static void showPopup(View anchorView, ListView listView, String connectivityType) {

        Context context = anchorView.getContext();

        View popupView = LayoutInflater.from(context).inflate(R.layout.popup_layout, null);

        PopupWindow popupWindow = new PopupWindow(
                popupView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);

        TextView selectall = popupView.findViewById(R.id.select_all);
        TextView clearall = popupView.findViewById(R.id.clear_all);

        // Get the list of checkboxes from the adapter
        List<CheckBox> checkboxesInColumn = ((MainActivity.AppAdapter) listView.getAdapter()).getCheckBoxesInColumn(connectivityType);

        selectall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                for (CheckBox checkbox : checkboxesInColumn) {
                    checkbox.setChecked(true);
                }

                // Dismiss the popup
                popupWindow.dismiss();
            }
        });

        clearall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {

                for (CheckBox checkbox : checkboxesInColumn) {
                    checkbox.setChecked(false);
                }
                // Dismiss the popup
                popupWindow.dismiss();

            }
        });
        // Show the pop-up at the center of the screen
        popupWindow.showAtLocation(anchorView, Gravity.CENTER, 0, 0);

    }
     */
}
