package com.doczis.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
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

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge()

        openFileLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            uri?.let {
                val name = FileSaveManager.getFileName(this, it, "").lowercase()
                val cls = when {
                    name.endsWith(".pdf") -> com.doczis.app.ui.pdfviewer.PdfViewerActivity::class.java
                    name.endsWith(".docx") || name.endsWith(".pptx") -> com.doczis.app.ui.documentviewer.DocumentViewerActivity::class.java
                    name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".gif") -> com.doczis.app.ui.imageviewer.ImageViewerActivity::class.java
                    else -> com.doczis.app.ui.pdfviewer.PdfViewerActivity::class.java
                }
                val intent = android.content.Intent(this, cls).apply {
                    data = it
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(intent)
            }
        }

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.pageChip.text = destination.label
            val isHome = destination.id == R.id.homeFragment
            val isTool = destination.id == R.id.toolsFragment
            val isSettings = destination.id == R.id.settingsFragment
            binding.searchButton.isVisible = isHome
            binding.settingsButton.isVisible = !isSettings && !isTool

            if (!isHome && !isTool) {
                showNormalHeader()
            }

            val showBottomBar = destination.id in listOf(
                R.id.homeFragment, R.id.documentsFragment,
                R.id.toolsFragment, R.id.settingsFragment
            )
            binding.bottomNavigation.isVisible = showBottomBar
            binding.aiFloatingButton.isVisible = showBottomBar
            val isAi = destination.id == R.id.aiAssistantFragment
            binding.appHeader.isVisible = !isAi
            binding.navHostFragment.updatePadding(top = if (isAi) statusBarTopInset else 0)
            applyBottomInsets()
            setFabVisible(showBottomBar && !isAi)

            when (destination.id) {
                R.id.homeFragment -> binding.bottomNavigation.menu.findItem(R.id.homeFragment).isChecked = true
                R.id.documentsFragment -> binding.bottomNavigation.menu.findItem(R.id.documentsFragment).isChecked = true
                R.id.toolsFragment -> binding.bottomNavigation.menu.findItem(R.id.toolsFragment).isChecked = true
                R.id.settingsFragment -> binding.bottomNavigation.menu.findItem(R.id.settingsFragment).isChecked = true
            }
        }

        binding.settingsButton.setOnClickListener {
            val options = NavOptions.Builder()
                .setPopUpTo(R.id.homeFragment, false)
                .build()
            navController.navigate(R.id.settingsFragment, null, options)
        }

        binding.centerFab.setOnClickListener {
            openFileLauncher?.launch(arrayOf(
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "image/png",
                "image/jpeg",
                "image/webp",
                "image/gif"
            ))
        }

        binding.aiFloatingButton.setOnClickListener {
            val options = NavOptions.Builder()
                .setPopUpTo(R.id.homeFragment, false)
                .build()
            navController.navigate(R.id.aiAssistantFragment, null, options)
        }
        setupDraggableAiButton()

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            navController.popBackStack(R.id.homeFragment, false)
            when (item.itemId) {
                R.id.homeFragment -> {
                    navController.navigate(R.id.homeFragment)
                }
                R.id.documentsFragment -> {
                    navController.navigate(R.id.documentsFragment)
                }
                R.id.toolsFragment -> {
                    navController.navigate(R.id.toolsFragment)
                }
                R.id.settingsFragment -> {
                    navController.navigate(R.id.settingsFragment)
                }
            }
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
        val density = resources.displayMetrics.density
        val navVisible = binding.bottomNavigation.isVisible
        binding.navHostFragment.updatePadding(
            bottom = maxOf(if (navVisible) 0 else navBarBottomInset, imeBottomInset)
        )
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra("open_ai_assistant", false) == true) {
            val navHostFragment = supportFragmentManager
                .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
            val navController = navHostFragment.navController
            val bundle = Bundle().apply {
                intent.getStringExtra("document_uri")?.let { putString("document_uri", it) }
            }
            navController.navigate(R.id.aiAssistantFragment, bundle)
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
        val backStackEntry = navController.getBackStackEntry(R.id.homeFragment)
        return ViewModelProvider(backStackEntry)[HomeViewModel::class.java]
    }

    private fun setupDraggableAiButton() {
        val btn = binding.aiFloatingButton
        val prefs = getSharedPreferences("doczis_ui", MODE_PRIVATE)
        var dRawX = 0f
        var dRawY = 0f
        var startTx = 0f
        var startTy = 0f
        var dragging = false
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        btn.post {
            if (prefs.contains("ai_fab_tx")) {
                btn.translationX = prefs.getFloat("ai_fab_tx", 0f)
                btn.translationY = prefs.getFloat("ai_fab_ty", 0f)
            }
        }
        btn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    dRawX = ev.rawX
                    dRawY = ev.rawY
                    startTx = v.translationX
                    startTy = v.translationY
                    dragging = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!dragging && (kotlin.math.abs(ev.rawX - dRawX) > slop ||
                                kotlin.math.abs(ev.rawY - dRawY) > slop)
                    ) {
                        dragging = true
                    }
                    if (dragging) {
                        val parent = v.parent as android.view.ViewGroup
                        v.translationX = (startTx + (ev.rawX - dRawX))
                            .coerceIn(-(v.left.toFloat()), (parent.width - v.right).toFloat())
                        v.translationY = (startTy + (ev.rawY - dRawY))
                            .coerceIn(-(v.top.toFloat()), (parent.height - v.bottom).toFloat())
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    prefs.edit()
                        .putFloat("ai_fab_tx", v.translationX)
                        .putFloat("ai_fab_ty", v.translationY)
                        .apply()
                    if (!dragging) v.performClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun setFabVisible(visible: Boolean) {
        val fab = binding.centerFab
        binding.fabLabel.isVisible = visible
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
