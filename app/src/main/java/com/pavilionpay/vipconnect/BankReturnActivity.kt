package com.pavilionpay.vipconnect

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Receives the bank-return App Link (`https://<vip.bankReturnHost><vip.bankReturnPath>`) that brings the patron back
 * from their bank's app after they approve the connection.
 *
 * It only brings the app forward. The Auth Tab (or Custom Tab) with VIP Connect is still open in this app's task,
 * where the patron left it, so this Activity finishes at once and the tab shows again; VIP Connect carries on.
 * Do not close or restart the VIP Connect tab when the link arrives: that loses the bank connection in progress.
 *
 * If the app was not running, there is no tab to go back to, so it opens the home screen instead.
 */
class BankReturnActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isTaskRoot) {
            startActivity(Intent(this, MainActivity::class.java))
        }
        finish()
    }
}
