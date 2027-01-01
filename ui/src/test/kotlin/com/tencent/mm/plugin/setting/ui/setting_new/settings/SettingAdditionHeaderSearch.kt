package com.tencent.mm.plugin.setting.ui.setting_new.settings

import android.app.Activity
import androidx.recyclerview.widget.RecyclerView

/** Stands for WeChat's search box on the settings page. Only getContext, which is inherited there, has kept its name. */
@Suppress("unused", "UNUSED_PARAMETER")
class SettingAdditionHeaderSearch(private val activity: Activity) {
    fun getContext(): Activity = activity
    fun k8(): Int = 1
    fun x8(holder: RecyclerView.Holder, box: Int, position: Int) = Unit
}
