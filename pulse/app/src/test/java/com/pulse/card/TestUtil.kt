package com.pulse.card

import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar

/** The layout engine can't draw animated vectors: show each border-timer line as its full static outline. */
fun staticRings(v: View) {
    if (v is ProgressBar && v.id == R.id.ring) {
        val tint = v.indeterminateTintList
        v.indeterminateDrawable = v.context.getDrawable(R.drawable.ring_track_a22)!!.mutate().apply { setTintList(tint) }
        v.isIndeterminate = true
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) staticRings(v.getChildAt(i))
}
