package com.apextech.shell

import android.app.Activity
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * Lector de QR de Google Play Services: la cámara la maneja el sistema, así que
 * Apex no necesita permiso de cámara para esto y el APK casi no crece.
 */
object QrScan {
    fun scan(a: Activity, onResult: (String) -> Unit, onError: (String) -> Unit) {
        try {
            val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(a, opts).startScan()
                .addOnSuccessListener { b -> b.rawValue?.let(onResult) ?: onError("el qr está vacío") }
                .addOnFailureListener { e -> onError(if (e.message?.contains("module", true) == true) "descargando el lector de qr de google: probá en unos segundos" else "no se pudo abrir el lector de qr") }
        } catch (e: Exception) {
            onError("este teléfono no tiene el lector de qr de google: usá \"pegar código\"")
        }
    }
}
