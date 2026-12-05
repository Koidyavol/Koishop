package com.koishop.supermarket

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        window.statusBarColor = android.graphics.Color.rgb(21, 61, 54)
        window.navigationBarColor = android.graphics.Color.rgb(21, 61, 54)
        setContentView(SupermarketGameView(this))
    }
}
