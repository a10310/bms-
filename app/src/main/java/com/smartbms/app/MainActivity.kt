package com.smartbms.app

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private val characteristicViews = mutableMapOf<String, TextView>()
    private var gatt: BluetoothGatt? = null
    private val devices = linkedMapOf<String, BluetoothDevice>()
    private val btAdapter: BluetoothAdapter? get() = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val scanner get() = btAdapter?.bluetoothLeScanner

    private fun permissionsOk(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 10); return false }
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 24, 18, 16) }
        root.addView(TextView(this).apply { text = "Smart BMS"; textSize = 27f; gravity = Gravity.CENTER; setPadding(0,0,0,10) })
        status = TextView(this).apply { text = "מוכן לסריקת בקרי סוללה"; textSize = 16f; setPadding(0,8,0,12) }
        root.addView(status)
        root.addView(Button(this).apply { text = "סרוק בקרי BMS בסביבה"; setOnClickListener { startScan() } })
        root.addView(Button(this).apply { text = "התנתק"; setOnClickListener { closeConnection() } })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0,12,0,0) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        if (btAdapter == null) status.text = "המכשיר אינו תומך ב-Bluetooth"
    }

    private fun closeConnection() {
        try { gatt?.disconnect(); gatt?.close() } catch (_: SecurityException) {}
        gatt = null
        status.text = "נותק"
    }

    private fun startScan() {
        if (!permissionsOk()) return
        if (btAdapter?.isEnabled != true) { status.text = "יש להפעיל Bluetooth בטלפון"; return }
        devices.clear(); list.removeAllViews(); status.text = "סורק למשך 15 שניות…"
        try { scanner?.startScan(scanCallback) } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
        list.postDelayed({
            try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
            status.text = "הסריקה הסתיימה. התקנים שנמצאו: " + devices.size
        }, 15000)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val address = try { device.address } catch (_: SecurityException) { return }
            if (devices.containsKey(address)) return
            devices[address] = device
            val name = try { device.name ?: result.scanRecord?.deviceName ?: "התקן ללא שם" } catch (_: SecurityException) { "התקן Bluetooth" }
            runOnUiThread {
                list.addView(Button(this@MainActivity).apply {
                    text = name + "\n" + address + " • RSSI " + result.rssi + " dBm"
                    setOnClickListener { connect(device, name) }
                })
            }
        }
        override fun onScanFailed(errorCode: Int) { runOnUiThread { status.text = "הסריקה נכשלה: " + errorCode } }
    }

    private fun connect(device: BluetoothDevice, name: String) {
        if (!permissionsOk()) return
        try {
            status.text = "מתחבר אל " + name + "…"
            gatt?.close()
            characteristicViews.clear()
            gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
    }

    private fun renderServices(g: BluetoothGatt) {
        list.removeAllViews()
        characteristicViews.clear()
        status.text = "מחובר • נמצאו " + g.services.size + " שירותים. ניתן לקרוא מאפיינים גולמיים."
        g.services.forEach { service ->
            list.addView(TextView(this).apply {
                text = "שירות\n" + service.uuid
                textSize = 15f
                setPadding(0,14,0,6)
            })
            service.characteristics.forEach { ch ->
                val id = ch.uuid.toString()
                val props = mutableListOf<String>()
                if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) props.add("קריאה")
                if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) props.add("התראות")
                if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) props.add("כתיבה")
                val valueView = TextView(this).apply {
                    text = "UUID: $id\nמאפיינים: " + props.joinToString(", ") + "\nערך: טרם נקרא"
                    textSize = 12f
                    setPadding(8,4,8,4)
                }
                characteristicViews[id] = valueView
                list.addView(valueView)
                if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) {
                    list.addView(Button(this).apply {
                        text = "קרא ערך גולמי"
                        setOnClickListener {
                            try {
                                status.text = "קורא " + id
                                val accepted = g.readCharacteristic(ch)
                                if (!accepted) status.text = "הבקר לא קיבל את בקשת הקריאה"
                            } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
                        }
                    })
                }
            }
        }
        list.addView(TextView(this).apply {
            text = "\nנתוני מתח, זרם, טמפרטורה, אחוז סוללה ומצבי טעינה/פריקה יופיעו לאחר זיהוי ופענוח הפרוטוקול של הבקר. אין לשלוח פקודות שינוי ללא התאמה מאומתת."
            textSize = 13f
            setPadding(0,18,0,20)
        })
    }

    private fun showReadResult(characteristic: BluetoothGattCharacteristic, bytes: ByteArray, resultCode: Int) {
        val id = characteristic.uuid.toString()
        val hex = bytes.joinToString(" ") { "%02X".format(it) }
        val view = characteristicViews[id]
        runOnUiThread {
            if (resultCode == BluetoothGatt.GATT_SUCCESS) {
                view?.text = "UUID: $id\nערך גולמי (HEX): " + if (hex.isBlank()) "(ריק)" else hex
                status.text = "הקריאה הסתיימה. פענוח הנתון תלוי בפרוטוקול הבקר."
            } else {
                view?.text = "UUID: $id\nקריאה נכשלה: $resultCode"
                status.text = "קריאת המאפיין נכשלה"
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            runOnUiThread {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    status.text = "מחובר. קורא שירותים…"
                    try { g.discoverServices() } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    status.text = "החיבור נותק. קוד: " + statusCode
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            runOnUiThread {
                if (statusCode != BluetoothGatt.GATT_SUCCESS) status.text = "קריאת השירותים נכשלה: " + statusCode
                else renderServices(g)
            }
        }

        @Deprecated("Deprecated by Android; retained for Android 12 and lower")
        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
            showReadResult(characteristic, characteristic.value ?: byteArrayOf(), statusCode)
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, statusCode: Int) {
            showReadResult(characteristic, value, statusCode)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { scanner?.stopScan(scanCallback); gatt?.close() } catch (_: Exception) {}
    }
}
