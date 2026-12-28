package com.doczis.app.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.doczis.app.databinding.FragmentMainPagerBinding
import com.doczis.app.ui.documents.DocumentsFragment
import com.doczis.app.ui.home.HomeFragment
import com.doczis.app.ui.settings.SettingsFragment
import com.doczis.app.ui.tools.ToolsFragment

class MainPagerFragment : Fragment() {

    private var _binding: FragmentMainPagerBinding? = null
    private val binding get() = _binding!!

    /**
     * Forwarded page-selection changes. Registered against every new [ViewPager2]
     * in [onViewCreated] (the view is recreated whenever a tool screen is opened
     * and the user comes back, which would otherwise silently drop the listener
     * and leave the header on a stale page title).
     */
    var onPageChange: ((Int) -> Unit)? = null

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            onPageChange?.invoke(position)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMainPagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.mainPager.apply {
            adapter = PagerAdapter(this@MainPagerFragment)
            isUserInputEnabled = true
            offscreenPageLimit = 3
            registerOnPageChangeCallback(pageChangeCallback)
        }
        onPageChange?.invoke(binding.mainPager.currentItem)
    }

    fun setPage(index: Int) {
        if (index in 0..3) binding.mainPager.setCurrentItem(index, true)
    }

    /** Current pager position, or -1 if the pager view is not created yet. */
    val currentPage: Int
        get() = _binding?.mainPager?.currentItem ?: -1

    class PagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
        override fun getItemCount(): Int = 4
        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> HomeFragment()
            1 -> DocumentsFragment()
            2 -> ToolsFragment()
            else -> SettingsFragment()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}