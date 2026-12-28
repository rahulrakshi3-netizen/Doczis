package com.doczis.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import com.doczis.app.databinding.ActivityMainBinding
import com.doczis.app.ui.home.HomeViewModel
import com.doczis.app.util.DocumentAccess
import com.doczis.app.util.FileSaveManager
import com.doczis.app.util.UpdateChecker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var searchJob: Job? = null
    private var openFileLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>? = null
    private var navBarBottomInset = 0
    private var imeBottomInset = 0
    private var statusBarTopInset = 0
    private var currentPager = 0
    private var toolsListMode = false
    private var documentsGridMode = false

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge()
        toolsListMode = getSharedPreferences("doczis_ui", MODE_PRIVATE)
            .getBoolean("tools_view_mode", false)
        documentsGridMode = getSharedPreferences("doczis_ui", MODE_PRIVATE)
            .getBoolean("documents_view_mode", false)

        openFileLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            uri?.let {
                try {
                    DocumentAccess.persistReadPermission(this, it)
                    val name = FileSaveManager.getFileName(this, it, "")
                    val cls = com.doczis.app.util.ViewerRouter.viewerFor(name)
                    if (cls == null) {
                        android.widget.Toast.makeText(
                            this,
                            "Doczis can't open \"$name\".\nSupported: ${com.doczis.app.util.ViewerRouter.SUPPORTED_HINT}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                        return@let
                    }
                    val intent = android.content.Intent(this, cls).apply {
                        // setDataAndType: Intent.setType() clears the data URI and
                        // Intent.setData() clears the type, so setting them one by
                        // one used to leave the viewer without a URI.
                        setDataAndType(it, com.doczis.app.util.ViewerRouter.mimeTypeFor(name))
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        putExtra("file_name", name)
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    com.doczis.app.util.ErrorHandler.logError("openDocument", e)
                    android.widget.Toast.makeText(
                        this,
                        "Couldn't open that file: ${e.message ?: "unknown error"}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.pageChip.text = destination.label
            val isPager = destination.id == R.id.mainPagerFragment
            val isAi = destination.id == R.id.aiAssistantFragment

            if (!isPager) showNormalHeader()

            binding.bottomNavigation.isVisible = isPager
            binding.aiFloatingButton.isVisible = isPager && currentPager != 3
            binding.appHeader.isVisible = !isAi
            binding.navHostFragment.updatePadding(top = if (isAi) statusBarTopInset else 0)
            applyBottomInsets()
            setFabVisible(isPager && !isAi)

            if (isPager) attachPagerSync() else updateHeaderForPage(currentPager, false)
        }

        binding.settingsButton.setOnClickListener {
            getPager()?.let { pager ->
                popToPager()
                pager.setPage(3)
            }
        }

        binding.viewToggleButton.setOnClickListener {
            toolsListMode = !toolsListMode
            getSharedPreferences("doczis_ui", MODE_PRIVATE)
                .edit()
                .putBoolean("tools_view_mode", toolsListMode)
                .apply()
            updateToolsToggleIcon()
            getToolsFragment()?.setListMode(toolsListMode)
        }

        binding.documentsViewToggleButton.setOnClickListener {
            documentsGridMode = !documentsGridMode
            getSharedPreferences("doczis_ui", MODE_PRIVATE)
                .edit()
                .putBoolean("documents_view_mode", documentsGridMode)
                .apply()
            updateDocumentsToggleIcon()
            getDocumentsFragment()?.setGridMode(documentsGridMode)
        }

        binding.centerFab.setOnClickListener {
            // Show every file instead of filtering by MIME: many providers hand
            // out generic types for .xlsx/.docx, which used to hide them here.
            openFileLauncher?.launch(arrayOf("*/*"))
        }

        setupDraggableAiButton()

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val page = when (item.itemId) {
                R.id.homeFragment -> 0
                R.id.documentsFragment -> 1
                R.id.toolsFragment -> 2
                R.id.settingsFragment -> 3
                else -> -1
            }
            if (page < 0) return@setOnItemSelectedListener false
            popToPager()
            getPager()?.setPage(page)
            true
        }

        binding.searchButton.setOnClickListener {
            showSearchHeader()
        }

        binding.searchBackButton.setOnClickListener {
            showNormalHeader()
            getHomeViewModel()?.search("")
        }

        binding.searchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchJob?.cancel()
                searchJob = lifecycleScope.launch {
                    delay(300)
                    getHomeViewModel()?.search(s?.toString() ?: "")
                }
            }
        })

        requestNotificationPermission()
        UpdateChecker.check(this, this)

        handleIntent(intent)

        maybeShowTutorial()
        setupPagerSync()
    }

    private fun setupPagerSync() {
        binding.mainRoot.postDelayed({
            attachPagerSync()
        }, 100)
    }

    /**
     * (Re-)attaches the pager page-change callback and resyncs the header from
     * the pager's current position. Called whenever the pager becomes the current
     * destination, because navigating to a tool destroys the pager's view and the
     * ViewPager2 is recreated without its previous listener.
     */
    private fun attachPagerSync() {
        val pager = getPager() ?: return
        val pageChange: (Int) -> Unit = { position ->
            currentPager = position
            updateHeaderForPage(position, true)
            binding.bottomNavigation.menu.findItem(pageToTab(position)).isChecked = true
        }
        pager.onPageChange = pageChange
        val current = pager.currentPage
        if (current >= 0) {
            currentPager = current
            updateHeaderForPage(current, true)
            binding.bottomNavigation.menu.findItem(pageToTab(current)).isChecked = true
        }
    }

    private fun getPager(): com.doczis.app.ui.main.MainPagerFragment? {
        val navHost = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment ?: return null
        return navHost.childFragmentManager.fragments.firstOrNull {
            it is com.doczis.app.ui.main.MainPagerFragment
        } as? com.doczis.app.ui.main.MainPagerFragment
    }

    private fun pageToTab(page: Int): Int = when (page) {
        1 -> R.id.documentsFragment
        2 -> R.id.toolsFragment
        3 -> R.id.settingsFragment
        else -> R.id.homeFragment
    }

    private fun updateHeaderForPage(page: Int, isPager: Boolean) {
        if (!isPager) {
            binding.headerSubtitle.isVisible = false
            binding.searchButton.isVisible = false
            binding.settingsButton.isVisible = false
            binding.viewToggleButton.isVisible = false
            binding.documentsViewToggleButton.isVisible = false
            return
        }
        if (page != 0 && binding.searchContent.isVisible) {
            getHomeViewModel()?.search("")
            showNormalHeader()
        }
        binding.pageChip.text = when (page) {
            1 -> "Documents"
            2 -> "Tools"
            3 -> "Settings"
            else -> "DOCZIS"
        }
        binding.headerSubtitle.isVisible = page == 0
        binding.searchButton.isVisible = page == 0
        binding.settingsButton.isVisible = page != 3
        binding.aiFloatingButton.isVisible = page != 3
        binding.viewToggleButton.isVisible = page == 2
        binding.documentsViewToggleButton.isVisible = page == 1
        if (page == 1) updateDocumentsToggleIcon()
        if (page == 2) updateToolsToggleIcon()
    }

    private fun updateToolsToggleIcon() {
        binding.viewToggleButton.setImageResource(
            if (toolsListMode) R.drawable.ic_view_grid else R.drawable.ic_view_list
        )
    }

    private fun updateDocumentsToggleIcon() {
        binding.documentsViewToggleButton.setImageResource(
            if (documentsGridMode) R.drawable.ic_view_list else R.drawable.ic_view_grid
        )
    }

    private fun getToolsFragment(): com.doczis.app.ui.tools.ToolsFragment? {
        val pager = getPager() ?: return null
        return pager.childFragmentManager.fragments.firstOrNull {
            it is com.doczis.app.ui.tools.ToolsFragment
        } as? com.doczis.app.ui.tools.ToolsFragment
    }

    private fun getDocumentsFragment(): com.doczis.app.ui.documents.DocumentsFragment? {
        val pager = getPager() ?: return null
        return pager.childFragmentManager.fragments.firstOrNull {
            it is com.doczis.app.ui.documents.DocumentsFragment
        } as? com.doczis.app.ui.documents.DocumentsFragment
    }

    private fun popToPager() {
        val navController = (supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment)?.navController ?: return
        if (navController.currentDestination?.id != R.id.mainPagerFragment) {
            navController.popBackStack(R.id.mainPagerFragment, false)
        }
    }

    fun openPage(page: Int) {
        popToPager()
        getPager()?.setPage(page)
    }

    fun updateHomeHeaderSubtitle(text: String) {
        binding.headerSubtitle.text = text
    }

    private fun maybeShowTutorial() {
        // Onboarding is disabled to keep the app fully usable.
    }

    companion object {
        /**
         * Shows the single AI-chat onboarding step (spotlight on the model + effort
         * chips) the first time the chat screen opens. Called from AiAssistantFragment.
         */
        fun showAiChatModelTutorial(
            activity: MainActivity,
            modelChip: View,
            effortChip: View
        ) {
            // Onboarding is disabled to keep the app fully usable.
        }
    }

    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            imeBottomInset =
                if (insets.isVisible(WindowInsetsCompat.Type.ime()))
                    insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                else 0
            binding.appHeader.layoutParams.height = (56 * density).toInt() + bars.top
            binding.normalContent.updatePadding(top = bars.top)
            binding.bottomNavigation.layoutParams.height = (80 * density).toInt() + bars.bottom
            navBarBottomInset = bars.bottom
            statusBarTopInset = bars.top
            binding.appHeader.requestLayout()
            binding.bottomNavigation.requestLayout()
            applyBottomInsets()
            insets
        }
    }

    private fun applyBottomInsets() {
        val navVisible = binding.bottomNavigation.isVisible
        binding.navHostFragment.updatePadding(
            bottom = if (navVisible) 0 else maxOf(navBarBottomInset, imeBottomInset)
        )
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra("open_ai_assistant", false) == true) {
            intent.removeExtra("open_ai_assistant")
            val navHostFragment = supportFragmentManager
                .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
            val navController = navHostFragment.navController
            val currentDest = navController.currentDestination?.id
            val bundle = Bundle().apply {
                intent.getStringExtra("document_uri")?.let { putString("document_uri", it) }
            }
            val options = NavOptions.Builder()
                .setPopUpTo(R.id.homeFragment, false)
                .build()
            if (currentDest == R.id.aiAssistantFragment) {
                navController.popBackStack()
                navController.navigate(R.id.aiAssistantFragment, bundle, options)
            } else {
                navController.navigate(R.id.aiAssistantFragment, bundle, options)
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun showNormalHeader() {
        binding.normalContent.isVisible = true
        binding.searchContent.isVisible = false
        binding.searchEditText.setText("")
        binding.searchEditText.clearFocus()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.searchEditText.windowToken, 0)
    }

    private fun showSearchHeader() {
        binding.normalContent.isVisible = false
        binding.searchContent.isVisible = true
        binding.searchEditText.post {
            binding.searchEditText.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.searchEditText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun getHomeViewModel(): HomeViewModel? {
        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment ?: return null
        val navController = navHostFragment.navController
        val backStackEntry = navController.getBackStackEntry(R.id.mainPagerFragment)
        return ViewModelProvider(backStackEntry)[HomeViewModel::class.java]
    }

    private fun setupDraggableAiButton() {
        val btn = binding.aiFloatingButton
        val prefs = getSharedPreferences("doczis_ui", MODE_PRIVATE)
        var downY = 0f
        var startTransY = 0f
        var dragging = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        btn.setOnClickListener {
            val navHost = supportFragmentManager
                .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment ?: return@setOnClickListener
            val options = NavOptions.Builder()
                .setPopUpTo(R.id.homeFragment, false)
                .build()
            navHost.navController.navigate(R.id.aiAssistantFragment, null, options)
        }

        val parent = btn.parent as? android.view.ViewGroup ?: return
        parent.post {
            val maxUp = maxOf(parent.height - btn.top - 260f, 0f)
            val savedY = prefs.getFloat("ai_fab_y", 0f)
            btn.translationY = savedY.coerceIn(-maxUp, 0f)
        }

        btn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    startTransY = v.translationY
                    dragging = false
                    v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(100).start()
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - downY
                    if (!dragging && kotlin.math.abs(dy) > touchSlop) dragging = true
                    if (dragging) {
                        val p = v.parent as? android.view.ViewGroup ?: return@setOnTouchListener true
                        val maxUp = maxOf(p.height - v.top - 260f, 0f)
                        v.translationY = (startTransY + dy).coerceIn(-maxUp, 0f)
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    prefs.edit().putFloat("ai_fab_y", v.translationY).apply()
                    if (!dragging) v.performClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun setFabVisible(visible: Boolean) {
        val fab = binding.centerFab
        fab.animate().cancel()
        if (visible) {
            fab.visibility = View.VISIBLE
            fab.alpha = 0f
            fab.scaleX = 0.8f
            fab.scaleY = 0.8f
            fab.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
        } else {
            fab.animate()
                .alpha(0f)
                .scaleX(0.8f)
                .scaleY(0.8f)
                .setDuration(160)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { fab.visibility = View.GONE }
                .start()
        }
    }
}
