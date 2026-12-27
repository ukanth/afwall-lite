package com.portgenix.lightwall;

import dao.Connectivity;
import dao.ConnectivityDao;

public class ConnectivityDatabaseHandler {

    private ConnectivityDao connectivityDao = App.getInstance().getConnectivityDao();

    public void handleDatabaseOperations(String packageName, boolean isCheckedWifi, boolean isCheckedData,boolean isCheckedVpn, boolean isCheckedLan, boolean isCheckedRoam) {
        Connectivity currentConnectivity = connectivityDao.getConnectivityByPackageName(packageName);


        if (currentConnectivity == null) {
            // No record found, insert new record
            connectivityDao.insertOrUpdateConnectivity(new Connectivity(packageName, isCheckedWifi, isCheckedData, isCheckedVpn, isCheckedLan, isCheckedRoam));
        } else {

            // Retrieve the current Wi-Fi and Data status from the existing record
            boolean currentWifiStatus = connectivityDao.isWifiEnabled(packageName);
            boolean currentDataStatus = connectivityDao.isDataEnabled(packageName);
            boolean currentVpnStatus = connectivityDao.isVpnEnabled(packageName);
            boolean currentLanStatus = connectivityDao.isLanEnabled(packageName);
            boolean currentRoamingStatus = connectivityDao.isRoamEnabled(packageName);

            // Check if the Wi-Fi status needs to be updated
            if (isCheckedWifi != currentWifiStatus) {
                connectivityDao.updateWifiStatus(packageName, isCheckedWifi);
            }

            // Check if the Data status needs to be updated
            if (isCheckedData != currentDataStatus) {
                connectivityDao.updateDataStatus(packageName, isCheckedData);
            }

            if (isCheckedVpn != currentVpnStatus) {
                connectivityDao.updateVpnStatus(packageName, isCheckedVpn);
            }

            // Check if the LAN status needs to be updated
            if (isCheckedLan != currentLanStatus) {
                connectivityDao.updateLanStatus(packageName, isCheckedLan);
            }

            // Check if the Roaming status needs to be updated
            if (isCheckedRoam != currentRoamingStatus) {
                connectivityDao.updateRoamStatus(packageName, isCheckedRoam);
            }

            // Check all are unchecked, then delete the row
            if (!isCheckedWifi && !isCheckedData && !isCheckedVpn && !isCheckedLan && !isCheckedRoam) {
                connectivityDao.deleteByPackageName(packageName);
            }
        }
    }
}
