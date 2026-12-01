package com.lcw.daissue.community

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import com.lcw.daissue.R
import com.lcw.daissue.home.HomeFragment

class ModeHomeFragment : Fragment(R.layout.fragment_mode_home) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        syncFeed()
    }

    override fun onResume() {
        super.onResume()
        syncFeed()
    }

    internal fun syncFeed() {
        if (view == null || childFragmentManager.isStateSaved) return
        val community = requireContext().getSharedPreferences("feed_mode", Context.MODE_PRIVATE)
            .getBoolean("community", false)
        val child = childFragmentManager.findFragmentById(R.id.feedContainer)
        if ((community && child is CommunityFragment) || (!community && child is HomeFragment)) return
        childFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.feedContainer, if (community) CommunityFragment() else HomeFragment())
            .commitNow()
    }
}
