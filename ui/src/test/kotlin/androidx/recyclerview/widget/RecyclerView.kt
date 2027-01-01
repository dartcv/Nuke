package androidx.recyclerview.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup

/** Stands for the library's class in WeChat, where only its members have kept their names. */
@Suppress("unused")
open class RecyclerView(context: Context?) : ViewGroup(context) {
    private var adapter: Adapter? = null

    fun getAdapter(): Adapter? = adapter
    fun setAdapter(adapter: Adapter?) = Unit.also { this.adapter = adapter }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit

    /** Has a row per entry of [kinds]; [views] makes the view of a kind. */
    class Adapter(private val kinds: List<Int>, private val views: (Int) -> View) {
        fun getItemCount() = kinds.size
        fun getItemViewType(position: Int) = kinds[position]
        fun createViewHolder(parent: ViewGroup, viewType: Int) = Holder(views(viewType))
    }

    class Holder(@JvmField val itemView: View) {
        @JvmField var mOwnerRecyclerView: RecyclerView? = null
    }
}
