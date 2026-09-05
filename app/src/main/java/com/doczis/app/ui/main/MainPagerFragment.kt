package com.doczis.app.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.doczis.app.databinding.FragmentMainPagerBinding
import com.doczis.app.ui.documents.DocumentsFragment
import com.doczis.app.ui.home.HomeFragment
import com.doczis.app.ui.settings.SettingsFragment
import com.doczis.app.ui.tools.ToolsFragment

class MainPagerFragment : Fragment() {

    private var _binding: FragmentMainPagerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMainPagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.mainPager.adapter = PagerAdapter(this)
        binding.mainPager.isUserInputEnabled = true
        binding.mainPager.offscreenPageLimit = 3
    }

    fun setPage(index: Int) {
        if (index in 0..3) binding.mainPager.setCurrentItem(index, true)
    }

    val currentPage: Int
        get() = binding.mainPager.currentItem

    fun registerPageChange(callback: (Int) -> Unit) {
        binding.mainPager.registerOnPageChangeCallback(object :
            androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                callback(position)
            }
        })
    }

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
