package com.yweb.ide

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    private data class EditorTab(
        var file: File,
        var buffer: String,
        var dirty: Boolean = false
    )

    private data class BookmarkEntry(
        val filePath: String,
        val fileName: String,
        val line: Int,
        val preview: String
    )

    private data class DialogOption(
        val icon: String,
        val title: String,
        val subtitle: String = "",
        val destructive: Boolean = false,
        val badgeColor: Int? = null
    )

    private data class DialogField(
        val label: String,
        val hint: String,
        val initial: String = "",
        val inputType: Int = InputType.TYPE_CLASS_TEXT,
        val isLtr: Boolean = false
    )

    // Colors (VS Code Dark+)
    private val colBg = 0xFF1E1E1E.toInt()
    private val colSidebar = 0xFF252526.toInt()
    private val colDialogHead = 0xFF2D2D30.toInt()
    private val colActivity = 0xFF333333.toInt()
    private val colTabInactive = 0xFF2D2D2D.toInt()
    private val colBorder = 0xFF3C3C3C.toInt()
    private val colDivider = 0xFF333337.toInt()
    private val colText = 0xFFD4D4D4.toInt()
    private val colMuted = 0xFF8C8C8C.toInt()
    private val colAccent = 0xFF007ACC.toInt()
    private val colGreen = 0xFF1F8A4C.toInt()
    private val colTeal = 0xFF4EC9B0.toInt()
    private val colYellow = 0xFFDCDCAA.toInt()
    private val colRed = 0xFFF48771.toInt()
    private val colDangerBg = 0xFF9E2F2F.toInt()
    private val colWarn = 0xFFCCA700.toInt()
    private val colConsole = 0xFF141414.toInt()

    private val supportEmail = "yaseerahmeedyosr314@gmail.com"
    private val appVersion = "4.2.0"
    private val legacyStorageReqCode = 2042
    private val termuxPermReqCode = 2043
    private val autoTriggerChars = setOf(':', '@', '.', '#', '$', '>', '<', '"', '\'')

    private lateinit var prefs: SharedPreferences
    private val uiHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()

    // Core State
    private lateinit var workspaceBaseDir: File
    private lateinit var projectRoot: File
    private lateinit var localServer: LocalProjectServer
    private lateinit var dbSyncManager: DatabaseSyncManager
    private lateinit var webLanguage: WebLanguage
    private lateinit var geminiAssistant: GeminiAssistant
    private lateinit var gitSyncManager: GitSyncManager
    private val foldingManager = CodeFoldingManager()
    private val collapsedFolderPaths = mutableSetOf<String>()
    private val hiddenFolderPaths = mutableSetOf<String>()
    private var isExternalFileOpened = false
    private var externalSourceUri: Uri? = null
    private val externalUriByTempPath = mutableMapOf<String, Uri>()
    private var pendingTermuxAction: (() -> Unit)? = null
    private var isDesktopPreviewMode = false
    private var showSuggestionBar = true
    private var showSymbolToolbar = true
    private data class CursorSpot(val tabIndex: Int, val line: Int, val col: Int)
    private val cursorHistory = mutableListOf<CursorSpot>()
    private var cursorHistoryIdx = -1
    private var suppressCursorHistory = false
    private val tabs = mutableListOf<EditorTab>()
    private var activeTabIndex = -1
    private val bookmarks = mutableListOf<BookmarkEntry>()
    @Volatile
    private var symbolSnapshot = ProjectSymbolSnapshot()
    private var isProgrammaticEdit = false
    private var lastToolbarMode = ""
    private var lastChipContextKey = ""
    private var activeDiagnostics = emptyList<DiagnosticItem>()
    private val consoleSessionCounter = AtomicInteger(0)
    private var consoleCollapsed = false
    private var sidebarVisible = true
    private var storagePromptedThisSession = false
    private var usingSharedWorkspace = false

    // Preview Zoom State
    private var previewBaseScale = 0f
    private var previewCurrentScale = 0f
    private var previewZoomFactor = 1f
    // Desktop-mode viewport enforcement state (v4.2.3): setInitialScale alone
    // does not change the layout width when the page carries
    // <meta name="viewport" content="width=device-width">, so we force
    // width=1280 into the page and verify window.innerWidth afterwards.
    private var desktopFitScale = 1f
    private var desktopViewportApplied = false
    private var desktopViewportVerifyAttempts = 0

    // Settings
    private var editorFontSize = 14f
    private var tabSize = 2
    private var wordWrap = false
    private var autoSave = true
    private var autoSyncDbWithTermux = true
    private var autoClosePairs = true
    private var showWhitespace = false
    private var autoHideExplorer = true
    private var volumeCursorEnabled = true
    private var volumeCursorMode = "horizontal" // horizontal | vertical
    private var serverMode = "local" // local | termux | custom
    private var termuxUrl = "http://127.0.0.1:8000"
    private var customUrl = ""
    private var aiEndpoint = ""
    private var aiModel = ""
    private var aiApiKey = ""

    // UI References
    private lateinit var rootFrame: FrameLayout
    private lateinit var projChipBtn: TextView
    private lateinit var problemsBadgeBtn: TextView
    private lateinit var undoBtn: TextView
    private lateinit var redoBtn: TextView
    private lateinit var tabsScroll: HorizontalScrollView
    private lateinit var tabsRow: LinearLayout
    private lateinit var activityBar: LinearLayout
    private lateinit var explorerPanel: LinearLayout
    private lateinit var explorerPathView: TextView
    private lateinit var explorerListCol: LinearLayout
    private lateinit var explorerCollapseAllBtn: TextView
    private lateinit var explorerPinBtn: TextView
    private lateinit var externalFileBanner: LinearLayout
    private lateinit var externalFileBannerText: TextView
    private lateinit var codeEditor: CodeEditor
    private lateinit var problemsPanel: LinearLayout
    private lateinit var problemsListCol: LinearLayout
    private lateinit var nextScroll: HorizontalScrollView
    private lateinit var nextRow: LinearLayout
    private lateinit var symScroll: HorizontalScrollView
    private lateinit var symRow: LinearLayout
    private lateinit var statusLangView: TextView
    private lateinit var statusPosView: TextView
    private lateinit var statusSrvView: TextView

    // Overlays
    private lateinit var previewOverlay: LinearLayout
    private lateinit var previewUrlInput: EditText
    private lateinit var previewWebView: WebView
    private lateinit var previewZoomBadge: TextView
    private lateinit var consoleScroll: ScrollView
    private lateinit var consoleText: TextView
    private lateinit var consoleToggleBtn: TextView

    private lateinit var settingsOverlay: LinearLayout
    private lateinit var settingsContentCol: LinearLayout

    private lateinit var aiOverlay: LinearLayout
    private lateinit var aiPromptInput: EditText
    private lateinit var aiOutputView: TextView
    private lateinit var aiOutputScroll: ScrollView
    private lateinit var aiIncludeCodeCheck: CheckBox
    private lateinit var aiSendBtn: TextView
    private lateinit var aiModelBadge: TextView

    // Debounced tasks
    private val lintRunnable = Runnable { runDiagnosticsAndSymbols() }
    private val autoSaveRunnable = Runnable {
        if (autoSave) saveActiveTab(silent = true)
    }

    // SAF Pickers
    private val openDocumentLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importDocumentUri(uri)
    }

    private val openTreeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) importTreeUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("yweb_v41_prefs", Context.MODE_PRIVATE)
        geminiAssistant = GeminiAssistant(prefs)
        gitSyncManager = GitSyncManager(this, prefs)
        loadPreferences()

        val targetDir = resolveWorkspaceBaseDir()
        workspaceBaseDir = targetDir.first
        usingSharedWorkspace = targetDir.second

        dbSyncManager = DatabaseSyncManager()
        dbSyncManager.ensureDatabaseDir(workspaceBaseDir)
        val guideDir = defaultGuideDir()
        StarterTemplates.ensureGuideProject(guideDir, this)

        val savedProjectPath = prefs.getString("last_project_path", null)
        val savedDir = if (!savedProjectPath.isNullOrBlank()) File(savedProjectPath) else null
        projectRoot = when {
            savedDir != null && savedDir.isDirectory && canAccessDir(savedDir) &&
                !savedDir.canonicalPath.equals(dbSyncManager.sharedDatabaseDir(workspaceBaseDir).canonicalPath, ignoreCase = true) &&
                !StarterTemplates.isUnmodifiedOldDemo(savedDir) -> savedDir
            else -> guideDir
        }
        ensureProjectIdFile(projectRoot)

        localServer = LocalProjectServer(preferredPort = 18080) { err ->
            uiHandler.post { appendConsole("ERR", err) }
        }
        localServer.start(projectRoot)

        webLanguage = WebLanguage(
            extension = "html",
            autoClosePairs = autoClosePairs,
            symbolProvider = { symbolSnapshot }
        )

        buildUi()
        applyEditorSettings()
        refreshProjectWorkspace()
        applyBottomBarsVisibility()
        updateUndoRedoButtons()
        handleIncomingOpenWithIntent(intent)

        if (!usingSharedWorkspace && !storagePromptedThisSession) {
            storagePromptedThisSession = true
            uiHandler.postDelayed({ promptStoragePermissionIfNeeded() }, 350L)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    previewOverlay.visibility == View.VISIBLE ||
                        settingsOverlay.visibility == View.VISIBLE ||
                        aiOverlay.visibility == View.VISIBLE -> closeAllOverlays()
                    explorerPanel.visibility == View.VISIBLE -> setExplorerVisible(false)
                    tabs.any { it.dirty } -> showUnsavedExitDialog()
                    else -> finish()
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingOpenWithIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!usingSharedWorkspace && hasStorageAccess()) {
            val shared = sharedWorkspaceDir()
            try {
                if (!shared.exists()) shared.mkdirs()
                if (shared.exists() && shared.canWrite()) {
                    val prevDir = workspaceBaseDir
                    workspaceBaseDir = shared
                    usingSharedWorkspace = true
                    val existingShared = shared.listFiles()?.isNotEmpty() == true
                    if (!existingShared && prevDir.exists() && prevDir.canonicalPath != shared.canonicalPath) {
                        copyDirRecursiveSafe(prevDir, shared)
                    }
                    dbSyncManager.ensureDatabaseDir(shared)
                    val guideDir = File(shared, "YwebGuide")
                    StarterTemplates.ensureGuideProject(guideDir, this)
                    val targetProj = File(shared, projectRoot.name)
                    projectRoot = if (targetProj.isDirectory && !StarterTemplates.isUnmodifiedOldDemo(targetProj)) targetProj else guideDir
                    ensureProjectIdFile(projectRoot)
                    savePreferences()
                    refreshProjectWorkspace()
                    toast("تم تفعيل مساحة العمل في Download/YwebWorkspace")
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (autoSave) saveAllDirtyTabs(silent = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        localServer.stop()
        ioExecutor.shutdownNow()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == legacyStorageReqCode && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            onResume()
        } else if (requestCode == termuxPermReqCode) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                val action = pendingTermuxAction
                pendingTermuxAction = null
                toast("تم منح صلاحية Termux بنجاح")
                action?.invoke()
            } else {
                pendingTermuxAction = null
                toast("لم تُمنح صلاحية RUN_COMMAND؛ سيتم نسخ الأمر للحافظة عند الحاجة")
            }
        }
    }

    // -------------------------------------------------------------------------
    // Volume Keys Cursor Movement
    // -------------------------------------------------------------------------
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (shouldHandleVolumeCursor() &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            try {
                val curLine = codeEditor.cursor.leftLine
                val curCol = codeEditor.cursor.leftColumn
                val maxLine = (codeEditor.text.lineCount - 1).coerceAtLeast(0)
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                    if (volumeCursorMode == "vertical") {
                        val nl = (curLine - 1).coerceAtLeast(0)
                        val nc = curCol.coerceAtMost(codeEditor.text.getLine(nl).length)
                        codeEditor.setSelection(nl, nc)
                    } else {
                        val nextIdx = (codeEditor.text.getCharIndex(curLine, curCol) - 1).coerceAtLeast(0)
                        val pos = codeEditor.text.indexer.getCharPosition(nextIdx)
                        codeEditor.setSelection(pos.line, pos.column)
                    }
                } else {
                    if (volumeCursorMode == "vertical") {
                        val nl = (curLine + 1).coerceAtMost(maxLine)
                        val nc = curCol.coerceAtMost(codeEditor.text.getLine(nl).length)
                        codeEditor.setSelection(nl, nc)
                    } else {
                        val nextIdx = (codeEditor.text.getCharIndex(curLine, curCol) + 1).coerceAtMost(codeEditor.text.length)
                        val pos = codeEditor.text.indexer.getCharPosition(nextIdx)
                        codeEditor.setSelection(pos.line, pos.column)
                    }
                }
                return true
            } catch (_: Exception) {
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (shouldHandleVolumeCursor() &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun shouldHandleVolumeCursor(): Boolean {
        if (!volumeCursorEnabled) return false
        if (!::codeEditor.isInitialized) return false
        if (previewOverlay.visibility == View.VISIBLE ||
            settingsOverlay.visibility == View.VISIBLE ||
            aiOverlay.visibility == View.VISIBLE
        ) return false
        return codeEditor.hasFocus() || currentFocus === codeEditor
    }

    // -------------------------------------------------------------------------
    // Shared Download/YwebWorkspace Storage Helpers
    // -------------------------------------------------------------------------
    private fun sharedWorkspaceDir(): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(downloads, "YwebWorkspace")
    }

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun canAccessDir(dir: File): Boolean {
        return try {
            dir.exists() && dir.isDirectory && dir.canRead()
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveWorkspaceBaseDir(): Pair<File, Boolean> {
        if (hasStorageAccess()) {
            try {
                val shared = sharedWorkspaceDir()
                if (!shared.exists()) shared.mkdirs()
                if (shared.exists() && shared.canWrite()) {
                    return shared to true
                }
            } catch (_: Exception) {
            }
        }
        val fallback = File(getExternalFilesDir(null) ?: filesDir, "YwebWorkspace").apply { mkdirs() }
        return fallback to false
    }

    private fun promptStoragePermissionIfNeeded() {
        if (hasStorageAccess()) return
        showStyledConfirmDialog(
            title = "تفعيل مساحة العمل في التحميلات",
            message = "لتمكين Termux من تشغيل مشاريع PHP مباشرةً بدون خطأ Permission denied، يُفضّل منح Y-web صلاحية الوصول إلى الملفات لحفظ المشاريع داخل:\n/storage/emulated/0/Download/YwebWorkspace",
            positiveText = "تفعيل الصلاحية",
            negativeText = "لاحقاً",
            onPositive = { openStoragePermissionScreen() }
        )
    }

    private fun openStoragePermissionScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                    toast("فعّل صلاحية الملفات يدوياً من إعدادات التطبيق")
                }
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                legacyStorageReqCode
            )
        }
    }

    private fun copyDirRecursiveSafe(src: File, dst: File) {
        val children = src.listFiles() ?: return
        for (c in children) {
            if (c.name == ".yweb_trash" || c.name == ".git") continue
            val target = File(dst, c.name)
            if (c.isDirectory) {
                if (!target.exists()) target.mkdirs()
                copyDirRecursiveSafe(c, target)
            } else if (!target.exists()) {
                try {
                    c.copyTo(target, overwrite = false)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun loadPreferences() {
        editorFontSize = prefs.getFloat("font_size", 14f).coerceIn(10f, 24f)
        tabSize = prefs.getInt("tab_size", 2).let { if (it == 4) 4 else 2 }
        wordWrap = prefs.getBoolean("word_wrap", false)
        autoSave = prefs.getBoolean("auto_save", true)
        autoSyncDbWithTermux = prefs.getBoolean("auto_sync_db_termux", true)
        autoClosePairs = prefs.getBoolean("auto_close_pairs", true)
        showWhitespace = prefs.getBoolean("show_whitespace", false)
        autoHideExplorer = prefs.getBoolean("auto_hide_explorer", true)
        volumeCursorEnabled = prefs.getBoolean("volume_cursor_enabled", true)
        volumeCursorMode = prefs.getString("volume_cursor_mode", "horizontal") ?: "horizontal"
        serverMode = prefs.getString("server_mode", "local") ?: "local"
        termuxUrl = prefs.getString("termux_url", "http://127.0.0.1:8000") ?: "http://127.0.0.1:8000"
        customUrl = prefs.getString("custom_url", "") ?: ""
        aiEndpoint = prefs.getString("ai_endpoint", "") ?: ""
        aiModel = prefs.getString("ai_model", "") ?: ""
        aiApiKey = prefs.getString("ai_api_key", "") ?: ""
        collapsedFolderPaths.clear()
        prefs.getStringSet("collapsed_folders", emptySet())?.let { collapsedFolderPaths.addAll(it) }
        hiddenFolderPaths.clear()
        prefs.getStringSet("hidden_folders", emptySet())?.let { hiddenFolderPaths.addAll(it) }
        showSuggestionBar = prefs.getBoolean("show_suggestion_bar", true)
        showSymbolToolbar = prefs.getBoolean("show_symbol_toolbar", true)
    }

    private fun savePreferences() {
        prefs.edit()
            .putFloat("font_size", editorFontSize)
            .putInt("tab_size", tabSize)
            .putBoolean("word_wrap", wordWrap)
            .putBoolean("auto_save", autoSave)
            .putBoolean("auto_sync_db_termux", autoSyncDbWithTermux)
            .putBoolean("auto_close_pairs", autoClosePairs)
            .putBoolean("show_whitespace", showWhitespace)
            .putBoolean("auto_hide_explorer", autoHideExplorer)
            .putBoolean("volume_cursor_enabled", volumeCursorEnabled)
            .putString("volume_cursor_mode", volumeCursorMode)
            .putString("server_mode", serverMode)
            .putString("termux_url", termuxUrl)
            .putString("custom_url", customUrl)
            .putString("ai_endpoint", aiEndpoint)
            .putString("ai_model", aiModel)
            .putString("ai_api_key", aiApiKey)
            .putString("last_project_path", projectRoot.absolutePath)
            .putStringSet("collapsed_folders", HashSet(collapsedFolderPaths))
            .putStringSet("hidden_folders", HashSet(hiddenFolderPaths))
            .putBoolean("show_suggestion_bar", showSuggestionBar)
            .putBoolean("show_symbol_toolbar", showSymbolToolbar)
            .apply()
    }

    // -------------------------------------------------------------------------
    // UI Construction
    // -------------------------------------------------------------------------
    private fun buildUi() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(colBg)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        mainCol.addView(buildTitleBar())
        mainCol.addView(buildActionSubBar())
        mainCol.addView(buildTabsBar())
        mainCol.addView(buildExternalFileBanner())
        mainCol.addView(buildWorkspaceArea(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        mainCol.addView(buildProblemsPanel())
        mainCol.addView(buildNextWordBar())
        mainCol.addView(buildSymbolBar())
        mainCol.addView(buildStatusBar())

        rootFrame.addView(mainCol)

        previewOverlay = buildPreviewOverlay()
        settingsOverlay = buildSettingsOverlay()
        aiOverlay = buildAiOverlay()

        rootFrame.addView(previewOverlay)
        rootFrame.addView(settingsOverlay)
        rootFrame.addView(aiOverlay)

        setContentView(rootFrame)
    }

    private fun buildTitleBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colActivity)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        }

        val badge = TextView(this).apply {
            text = "Yw"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = pillDrawable(colAccent, 6)
        }

        val title = TextView(this).apply {
            text = "Y-web"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), 0, dp(6), 0)
        }

        projChipBtn = TextView(this).apply {
            text = "📂 YwebGuide"
            setTextColor(colTeal)
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = borderedDrawable(colTabInactive, colBorder, 6)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(6)
            }
            setOnClickListener { showProjectMenuDialog() }
        }

        val searchBtn = iconHeaderBtn("🔎", "بحث شامل") { showGlobalSearchDialog() }
        val saveBtn = iconHeaderBtn("💾", "حفظ") { saveActiveTab(silent = false) }
        val settingsBtn = iconHeaderBtn("⚙️", "الإعدادات") { openSettingsOverlay() }

        bar.addView(badge)
        bar.addView(title)
        bar.addView(projChipBtn)
        bar.addView(searchBtn)
        bar.addView(saveBtn)
        bar.addView(settingsBtn)
        return bar
    }

    private fun buildActionSubBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colSidebar)
            setPadding(dp(5), dp(4), dp(5), dp(4))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
        }

        // Swapped order: [☰ القائمة] first (far right in RTL), [▶ معاينة] immediately to its left
        val toggleMenuBtn = TextView(this).apply {
            text = "☰ القائمة"
            setTextColor(colText)
            textSize = 10.5f
            setPadding(dp(7), dp(5), dp(7), dp(5))
            background = borderedDrawable(colTabInactive, colBorder, 6)
            setOnClickListener { toggleSidebarVisibility() }
        }

        val previewBtn = TextView(this).apply {
            text = "▶ معاينة"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = pillDrawable(colGreen, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
            setOnClickListener { openPreviewOverlay() }
        }

        problemsBadgeBtn = TextView(this).apply {
            text = "⊗0 ⚠0"
            setTextColor(colYellow)
            textSize = 10f
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = borderedDrawable(colBg, colBorder, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
            setOnClickListener {
                problemsPanel.visibility = if (problemsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }

        val toolsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        undoBtn = compactToolbarBtn("↶", "تراجع (Undo)") {
            if (codeEditor.canUndo()) codeEditor.undo()
            updateUndoRedoButtons()
        }.apply {
            setOnLongClickListener { showUndoRedoExtendedMenu(); true }
        }
        redoBtn = compactToolbarBtn("↷", "إعادة (Redo)") {
            if (codeEditor.canRedo()) codeEditor.redo()
            updateUndoRedoButtons()
        }.apply {
            setOnLongClickListener { showUndoRedoExtendedMenu(); true }
        }
        val commentBtn = compactToolbarBtn("//", "تعليق") { toggleCommentSelection() }
        val fmtBtn = compactToolbarBtn("Fmt", "تنسيق") { formatActiveDocument() }
        val foldBtn = compactToolbarBtn("⊟", "طي الكتل") { showFoldMenuDialog() }
        val moreBtn = compactToolbarBtn("⋮", "أدوات المحرر") { showEditorToolsMenu() }

        toolsRow.addView(problemsBadgeBtn)
        toolsRow.addView(spacer)
        toolsRow.addView(undoBtn)
        toolsRow.addView(redoBtn)
        toolsRow.addView(commentBtn)
        toolsRow.addView(fmtBtn)
        toolsRow.addView(foldBtn)
        toolsRow.addView(moreBtn)
        toolsScroll.addView(toolsRow)

        bar.addView(toggleMenuBtn)
        bar.addView(previewBtn)
        bar.addView(toolsScroll)
        return bar
    }

    private fun buildTabsBar(): View {
        tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(colSidebar)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36))
        }
        tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        tabsScroll.addView(tabsRow)
        return tabsScroll
    }

    private fun buildWorkspaceArea(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        activityBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(colActivity)
            setPadding(dp(3), dp(6), dp(3), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.MATCH_PARENT)
        }
        activityBar.addView(activityIconBtn("📁", "المستكشف") { setExplorerVisible(explorerPanel.visibility != View.VISIBLE) })
        activityBar.addView(activityIconBtn("🌐", "معاينة") { openPreviewOverlay() })
        activityBar.addView(activityIconBtn("🤖", "مساعد AI (Gemini)") { openAiOverlay() })
        activityBar.addView(activityIconBtn("🔖", "العلامات") { showBookmarksDialog() })
        activityBar.addView(activityDrawableBtn(R.drawable.ic_github, "GitHub") { showGitHubSyncDialog() })

        val stage = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

        codeEditor = CodeEditor(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            colorScheme = DarkPlusColorScheme()
            setEditorLanguage(webLanguage)
            typefaceText = Typeface.MONOSPACE
            typefaceLineNumber = Typeface.MONOSPACE
            // v4.2.1 editor comfort: slightly taller lines for touch reading,
            // line numbers always visible, larger selection handles.
            isLineNumberEnabled = true
            isFirstLineNumberAlwaysVisible = true
            setLineNumberMarginLeft(dp(4).toFloat())
            setPadding(dp(2), dp(4), dp(2), dp(4))
            try { setCursorWidth(dp(2).toFloat()) } catch (_: Exception) { }
            try { setTextSize(editorFontSize) } catch (_: Exception) { }
            try { setLineSpacingMultiplier(1.15f) } catch (_: Exception) { }
        }

        try {
            val autoComp = codeEditor.getComponent(EditorAutoCompletion::class.java)
            autoComp.setAdapter(YwebCompletionAdapter())
            autoComp.setMaxHeight(dp(300))
        } catch (_: Exception) {
        }

        codeEditor.subscribeEvent(ContentChangeEvent::class.java) { event, _ ->
            if (isProgrammaticEdit) return@subscribeEvent
            val tab = tabs.getOrNull(activeTabIndex) ?: return@subscribeEvent
            tab.buffer = codeEditor.text.toString()
            tab.dirty = true
            renderTabs()
            updateProjectChip()
            updateUndoRedoButtons()
            uiHandler.removeCallbacks(lintRunnable)
            uiHandler.postDelayed(lintRunnable, 450L)
            uiHandler.removeCallbacks(autoSaveRunnable)
            if (autoSave) uiHandler.postDelayed(autoSaveRunnable, 1500L)
            updateContextToolbars()

            if (event.action == ContentChangeEvent.ACTION_INSERT &&
                event.changedText.length == 1 &&
                event.changedText[0] in autoTriggerChars
            ) {
                uiHandler.post { triggerCompletionSafely() }
            }
        }

        codeEditor.subscribeEvent(SelectionChangeEvent::class.java) { _, _ ->
            val ln = codeEditor.cursor.leftLine + 1
            val col = codeEditor.cursor.leftColumn + 1
            statusPosView.text = "Ln $ln, Col $col"
            recordCursorHistorySpot(codeEditor.cursor.leftLine, codeEditor.cursor.leftColumn)
            updateContextToolbars()
        }

        stage.addView(codeEditor)

        explorerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colSidebar)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(268), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.START
            }
        }
        val expHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colTabInactive)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val expTitle = TextView(this).apply {
            text = "المستكشف"
            setTextColor(colMuted)
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        explorerCollapseAllBtn = expHeaderBtn("⇅", "طي / توسيع المجلدات") { toggleCollapseAllFolders() }
        explorerPinBtn = expHeaderBtn("📌", "تثبيت / إلغاء تثبيت المستكشف") {
            autoHideExplorer = !autoHideExplorer
            updateExplorerPinButton()
            savePreferences()
            toast(if (!autoHideExplorer) "تم تثبيت المستكشف" else "إخفاء المستكشف تلقائياً عند فتح ملف")
        }
        updateExplorerPinButton()
        expHeader.addView(expTitle)
        expHeader.addView(explorerCollapseAllBtn)
        expHeader.addView(explorerPinBtn)
        expHeader.addView(expHeaderBtn("👁", "المجلدات المخفية") { showHiddenFoldersDialog() })
        expHeader.addView(expHeaderBtn("+📄", "ملف جديد") { showCreateFileDialog() })
        expHeader.addView(expHeaderBtn("+📁", "مجلد جديد") { showCreateFolderDialog() })
        expHeader.addView(expHeaderBtn("SAF", "استيراد") { showSafImportDialog() })
        expHeader.addView(expHeaderBtn("✕", "إغلاق") { setExplorerVisible(false) })

        explorerPathView = TextView(this).apply {
            setTextColor(colTeal)
            textSize = 10.5f
            setPadding(dp(8), dp(5), dp(8), dp(5))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }

        val expScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        explorerListCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(8))
        }
        expScroll.addView(explorerListCol)

        explorerPanel.addView(expHeader)
        explorerPanel.addView(explorerPathView)
        explorerPanel.addView(expScroll)
        stage.addView(explorerPanel)

        row.addView(activityBar)
        row.addView(stage)
        return row
    }

    private fun triggerCompletionSafely() {
        try {
            val autoComp = codeEditor.getComponent(EditorAutoCompletion::class.java)
            autoComp.requireCompletion()
        } catch (_: Exception) {
        }
    }

    private fun buildProblemsPanel(): View {
        problemsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colSidebar)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colTabInactive)
            setPadding(dp(10), dp(4), dp(8), dp(4))
        }
        val lbl = TextView(this).apply {
            text = "Problems • فحص الروابط"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val fixBtn = TextView(this).apply {
            text = "إصلاح سريع"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = pillDrawable(colAccent, 5)
            setOnClickListener { applyQuickFixToActiveTab() }
        }
        val closeBtn = miniActionBtn("✕") { problemsPanel.visibility = View.GONE }
        head.addView(lbl)
        head.addView(fixBtn)
        head.addView(closeBtn)

        val sc = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        problemsListCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        sc.addView(problemsListCol)
        problemsPanel.addView(head)
        problemsPanel.addView(sc)
        return problemsPanel
    }

    private fun buildNextWordBar(): View {
        nextScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(colSidebar)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
        }
        nextRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(3), dp(6), dp(3))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        nextScroll.addView(nextRow)
        return nextScroll
    }

    private fun buildSymbolBar(): View {
        symScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(colTabInactive)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
        }
        symRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        symScroll.addView(symRow)
        return symScroll
    }

    private fun buildStatusBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colAccent)
            setPadding(dp(10), 0, dp(10), 0)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24))
        }
        statusLangView = TextView(this).apply {
            text = "HTML • UTF-8"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusPosView = TextView(this).apply {
            text = "Ln 1, Col 1"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { showGoToLineDialog() }
        }
        statusSrvView = TextView(this).apply {
            text = "Server: :${localServer.port}"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setOnClickListener { showServerSettingsDialog() }
        }
        bar.addView(statusLangView)
        bar.addView(statusPosView)
        bar.addView(statusSrvView)
        return bar
    }

    // -------------------------------------------------------------------------
    // Full-Stage Preview Overlay (Zoomable WebView + Floating Zoom Bar + Console)
    // -------------------------------------------------------------------------
    private fun buildPreviewOverlay(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colActivity)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = borderedDrawable(colTabInactive, colBorder, 6)
            setOnClickListener { closeAllOverlays() }
        }

        previewUrlInput = EditText(this).apply {
            setTextColor(colText)
            setHintTextColor(colMuted)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = borderedDrawable(colBg, colBorder, 6)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    val typed = text.toString().trim()
                    if (typed.isNotEmpty()) previewWebView.loadUrl(typed)
                    true
                } else {
                    false
                }
            }
        }

        val reloadBtn = TextView(this).apply {
            text = "↻"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = pillDrawable(colGreen, 6)
            setOnClickListener { reloadPreviewCurrentTarget() }
        }

        val desktopBtn = TextView(this).apply {
            text = "📱"
            contentDescription = "تبديل وضع الهاتف / الحاسوب"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = borderedDrawable(colTabInactive, colBorder, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(5)
            }
            setOnClickListener { toggleDesktopPreviewMode(this) }
        }

        val termuxBtn = TextView(this).apply {
            text = "Termux"
            setTextColor(Color.WHITE)
            textSize = 10.5f
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = borderedDrawable(colTabInactive, colTeal, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(5)
            }
            setOnClickListener { showTermuxRunCommandDialog() }
        }

        val srvBtn = TextView(this).apply {
            text = "⚙ خادم"
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = pillDrawable(colAccent, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(5)
            }
            setOnClickListener { showServerSettingsDialog() }
        }

        topBar.addView(closeBtn)
        topBar.addView(previewUrlInput)
        topBar.addView(reloadBtn)
        topBar.addView(desktopBtn)
        topBar.addView(termuxBtn)
        topBar.addView(srvBtn)

        val webWrap = FrameLayout(this).apply {
            setBackgroundColor(colConsole)
            clipChildren = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        previewWebView = WebView(this).apply {
            minimumHeight = dp(260)
            setBackgroundColor(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.textZoom = 100
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val u = request?.url?.toString() ?: return false
                    previewUrlInput.setText(u)
                    return false
                }

                override fun onScaleChanged(view: WebView?, oldScale: Float, newScale: Float) {
                    if (newScale > 0f) {
                        // In desktop mode the on-screen percentage is the real
                        // fit scale (e.g. 28%), never a relative zoom ratio:
                        // relative math here used to show a fake "28%" while
                        // the page was still laid out at phone width.
                        if (isDesktopPreviewMode) {
                            previewCurrentScale = newScale
                            uiHandler.post {
                                if (::previewZoomBadge.isInitialized) {
                                    val pct = (desktopFitScale * previewZoomFactor * 100f).toInt().coerceIn(10, 400)
                                    previewZoomBadge.text = "$pct%"
                                }
                            }
                            return
                        }
                        if (previewBaseScale <= 0f) previewBaseScale = newScale
                        previewCurrentScale = newScale
                        val pct = ((newScale / previewBaseScale) * 100f).toInt().coerceIn(25, 400)
                        previewZoomFactor = (newScale / previewBaseScale).coerceIn(0.25f, 4f)
                        uiHandler.post {
                            if (::previewZoomBadge.isInitialized) {
                                previewZoomBadge.text = "$pct%"
                            }
                        }
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (isDesktopPreviewMode) {
                        // Do NOT re-apply the whole mode here: that would reset
                        // the initial scale mid-load. Just force/verify the
                        // 1280px viewport inside the page itself.
                        enforceDesktopViewport()
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!url.isNullOrBlank()) {
                        previewUrlInput.setText(url)
                        appendConsole("INFO", "Loaded: $url")
                    }
                    if (isDesktopPreviewMode) {
                        enforceDesktopViewport()
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        appendConsole("ERR", "${error?.description} (${request.url})")
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null) {
                        val level = when (consoleMessage.messageLevel()) {
                            ConsoleMessage.MessageLevel.ERROR -> "ERR"
                            ConsoleMessage.MessageLevel.WARNING -> "WARN"
                            else -> "LOG"
                        }
                        appendConsole(level, "${consoleMessage.message()} (line ${consoleMessage.lineNumber()})")
                    }
                    return true
                }
            }
        }

        val zoomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = borderedDrawable(0xDD252526.toInt(), colBorder, 18)
            setPadding(dp(4), dp(3), dp(4), dp(3))
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(dp(10), dp(10), dp(10), dp(10))
            }
        }

        val zoomOutBtn = TextView(this).apply {
            text = "−"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(3), dp(10), dp(3))
            setOnClickListener { applyPreviewZoomStep(zoomIn = false) }
        }

        previewZoomBadge = TextView(this).apply {
            text = "100%"
            setTextColor(colTeal)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(3), dp(6), dp(3))
            setOnClickListener { resetPreviewZoom() }
        }

        val zoomInBtn = TextView(this).apply {
            text = "+"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(3), dp(10), dp(3))
            setOnClickListener { applyPreviewZoomStep(zoomIn = true) }
        }

        zoomBar.addView(zoomOutBtn)
        zoomBar.addView(previewZoomBadge)
        zoomBar.addView(zoomInBtn)

        webWrap.addView(previewWebView)
        webWrap.addView(zoomBar)

        val consoleHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colTabInactive)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        val consoleLbl = TextView(this).apply {
            text = "Console (Live JS & Network)"
            setTextColor(colTeal)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val copyPhpBtn = miniActionBtn("أمر PHP Termux") { copyTermuxPhpCommand() }
        val clearBtn = miniActionBtn("مسح") { clearConsoleSession() }
        consoleToggleBtn = miniActionBtn("▾") { toggleConsoleCollapse() }

        consoleHead.addView(consoleLbl)
        consoleHead.addView(copyPhpBtn)
        consoleHead.addView(clearBtn)
        consoleHead.addView(consoleToggleBtn)

        consoleScroll = ScrollView(this).apply {
            setBackgroundColor(colConsole)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(74))
        }
        consoleText = TextView(this).apply {
            text = "[Console] Ready"
            setTextColor(0xFF9CDCFE.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        consoleScroll.addView(consoleText)

        container.addView(topBar)
        container.addView(webWrap)
        container.addView(consoleHead)
        container.addView(consoleScroll)
        return container
    }

    private fun applyPreviewZoomStep(zoomIn: Boolean) {
        try {
            val step = if (zoomIn) 1.25f else 0.8f
            val nextFactor = (previewZoomFactor * step).coerceIn(0.4f, 3.5f)
            if (nextFactor != previewZoomFactor) {
                val appliedRatio = nextFactor / previewZoomFactor
                previewWebView.zoomBy(appliedRatio)
                previewZoomFactor = nextFactor
                previewZoomBadge.text = "${(previewZoomFactor * 100f).toInt()}%"
            }
        } catch (_: Exception) {
            if (zoomIn) previewWebView.zoomIn() else previewWebView.zoomOut()
        }
    }

    private fun resetPreviewZoom() {
        try {
            if (isDesktopPreviewMode) {
                // Resetting zoom while in desktop mode must return to the
                // desktop fit scale, not to 100% (which would undo the
                // 1280px layout). Re-apply the mode and reload.
                applyPreviewViewportMode(log = false)
                previewZoomFactor = 1f
                previewZoomBadge.text = "${(desktopFitScale * 100f).toInt().coerceIn(10, 100)}%"
                val u = previewWebView.url
                if (!u.isNullOrBlank() && u != "about:blank") previewWebView.loadUrl(u)
                toast("تمت إعادة حجم وضع الحاسوب للملاءمة")
                return
            }
            if (previewCurrentScale > 0f && previewBaseScale > 0f) {
                val ratio = (previewBaseScale / previewCurrentScale).coerceIn(0.25f, 4f)
                previewWebView.zoomBy(ratio)
            } else if (previewZoomFactor != 1f) {
                previewWebView.zoomBy((1f / previewZoomFactor).coerceIn(0.25f, 4f))
            }
            previewWebView.settings.textZoom = 100
            previewZoomFactor = 1f
            previewZoomBadge.text = "100%"
            toast("تمت إعادة الحجم إلى 100%")
        } catch (_: Exception) {
            previewZoomFactor = 1f
            previewZoomBadge.text = "100%"
            previewWebView.reload()
        }
    }

    // -------------------------------------------------------------------------
    // Full-Screen Elegant Settings Overlay (Cards + Clean About Y-web)
    // -------------------------------------------------------------------------
    private fun buildSettingsOverlay(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colActivity)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val title = TextView(this).apply {
            text = "إعدادات Y-web"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "إغلاق ✕"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = pillDrawable(colAccent, 6)
            setOnClickListener { closeAllOverlays() }
        }
        header.addView(title)
        header.addView(closeBtn)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        settingsContentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(24))
        }
        scroll.addView(settingsContentCol)

        container.addView(header)
        container.addView(scroll)
        return container
    }

    private fun populateSettingsCards() {
        settingsContentCol.removeAllViews()

        val wsCard = createSettingsCard("مساحة العمل والتخزين")
        val wsStatus = if (usingSharedWorkspace) {
            "مجلد التحميلات المشترك (متاح مباشرةً لـ Termux)"
        } else {
            "مجلد داخلي مؤقت (فعّل الصلاحية للنقل إلى التحميلات)"
        }
        val wsInfo = TextView(this).apply {
            text = "${workspaceBaseDir.absolutePath}\n$wsStatus"
            setTextColor(if (usingSharedWorkspace) colTeal else colWarn)
            textSize = 11f
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        wsCard.addView(wsInfo)
        if (!hasStorageAccess()) {
            wsCard.addView(settingsRowButton("منح صلاحية الوصول إلى مجلد Download/YwebWorkspace") {
                openStoragePermissionScreen()
            })
        }
        if (!gitSyncManager.hasTermuxRunPermission() && gitSyncManager.isTermuxInstalled()) {
            wsCard.addView(settingsRowButton("منح صلاحية تشغيل أوامر Termux (RUN_COMMAND)") {
                requestTermuxRunPermissionIfNeeded { populateSettingsCards() }
            })
        }
        settingsContentCol.addView(wsCard)

        val dbCard = createSettingsCard("قواعد البيانات المشتركة (YwebWorkspace/database)")
        val dbDir = dbSyncManager.ensureDatabaseDir(workspaceBaseDir)
        val dbFiles = dbSyncManager.listDatabaseFiles(workspaceBaseDir)
        val dbInfo = TextView(this).apply {
            text = "${dbDir.absolutePath}\nالملفات المخزّنة: ${dbFiles.size} ملف (.sql / .sqlite / .db)"
            setTextColor(colTeal)
            textSize = 11f
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        dbCard.addView(dbInfo)
        dbCard.addView(settingsRowButton("المزامنة التلقائية لمجلد database مع Termux: ${if (autoSyncDbWithTermux) "مفعّلة" else "معطّلة"}") {
            autoSyncDbWithTermux = !autoSyncDbWithTermux
            savePreferences(); populateSettingsCards()
        })
        dbCard.addView(settingsRowButton("إدارة ملفات مجلد database (${dbFiles.size})") {
            closeAllOverlays(); showDatabaseFolderDialog()
        })
        dbCard.addView(settingsRowButton("حفظ قواعد المشروع الحالي إلى database ومزامنتها") {
            val res = dbSyncManager.syncProjectToCentralDb(projectRoot, workspaceBaseDir)
            runTermuxDbSyncInteractive(dumpMariaDb = true, importSqlFile = null)
            toast("تم حفظ ${res.copiedCount} ملف قاعدة إلى database")
        })
        settingsContentCol.addView(dbCard)

        val editorCard = createSettingsCard("المحرر والتنسيق")
        editorCard.addView(makeFontStepperRow())
        editorCard.addView(settingsRowButton("شريط الاقتراحات السريعة: ${if (showSuggestionBar) "مفعّل" else "معطّل"}") {
            showSuggestionBar = !showSuggestionBar
            applyBottomBarsVisibility(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("شريط الرموز و Tab: ${if (showSymbolToolbar) "مفعّل" else "معطّل"}") {
            showSymbolToolbar = !showSymbolToolbar
            applyBottomBarsVisibility(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("حجم المسافة البادئة (Tab Size): $tabSize مسافات") {
            tabSize = if (tabSize == 2) 4 else 2
            applyEditorSettings(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("التفاف الأسطر (Word Wrap): ${if (wordWrap) "مفعّل" else "معطّل"}") {
            wordWrap = !wordWrap
            applyEditorSettings(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("تحريك المؤشر بأزرار الصوت: ${if (volumeCursorEnabled) "مفعّل" else "معطّل"}") {
            volumeCursorEnabled = !volumeCursorEnabled
            savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("اتجاه أزرار الصوت: ${if (volumeCursorMode == "vertical") "أعلى / أسفل (Up / Down)" else "يمين / يسار (Left / Right)"}") {
            volumeCursorMode = if (volumeCursorMode == "vertical") "horizontal" else "vertical"
            savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("الحفظ التلقائي (Auto Save): ${if (autoSave) "مفعّل" else "معطّل"}") {
            autoSave = !autoSave
            savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("الإغلاق التلقائي للأقواس والاقتباسات: ${if (autoClosePairs) "مفعّل" else "معطّل"}") {
            autoClosePairs = !autoClosePairs
            applyEditorSettings(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("إظهار المسافات البيضاء (Whitespace): ${if (showWhitespace) "مفعّل" else "معطّل"}") {
            showWhitespace = !showWhitespace
            applyEditorSettings(); savePreferences(); populateSettingsCards()
        })
        editorCard.addView(settingsRowButton("إخفاء المستكشف تلقائياً عند فتح ملف: ${if (autoHideExplorer) "نعم" else "لا"}") {
            autoHideExplorer = !autoHideExplorer
            updateExplorerPinButton()
            savePreferences(); populateSettingsCards()
        })
        settingsContentCol.addView(editorCard)

        val srvCard = createSettingsCard("المعاينة والخادم (الوضع التقليدي المحلي)")
        val srvLabel = when (serverMode) {
            "termux" -> "Termux PHP ($termuxUrl)"
            "custom" -> "رابط مخصص (${customUrl.ifBlank { "غير محدد" }})"
            else -> "خادم محلي مدمج (:${localServer.port})"
        }
        srvCard.addView(settingsRowButton("الوضع الحالي: $srvLabel") { showServerSettingsDialog() })
        srvCard.addView(settingsRowButton("تشغيل PHP/MariaDB في Termux (RUN_COMMAND)") { showTermuxRunCommandDialog() })
        srvCard.addView(settingsRowButton("نسخ أمر تشغيل Termux PHP (:8000)") { copyTermuxPhpCommand() })
        srvCard.addView(settingsRowButton("فتح دليل الاستخدام داخل المعاينة") { openGuidePreview() })
        settingsContentCol.addView(srvCard)

        val projCard = createSettingsCard("المشاريع والقوالب الدراسية")
        projCard.addView(settingsRowButton("إنشاء ملف من قالب دراسي جاهز (HTML5 / PDO / JSON API / SQL)") {
            closeAllOverlays(); showStarterTemplatesDialog()
        })
        projCard.addView(settingsRowButton("استيراد ملف أو مجلد عبر مدير ملفات النظام (SAF)") {
            closeAllOverlays(); showSafImportDialog()
        })
        projCard.addView(settingsRowButton("سلة المحذوفات (استرجاع الملفات المحذوفة)") {
            closeAllOverlays(); showTrashDialog()
        })
        projCard.addView(settingsRowButton("المجلدات المخفية في المستكشف (${hiddenFolderPaths.size})") {
            closeAllOverlays(); showHiddenFoldersDialog()
        })
        projCard.addView(settingsRowButton("مزامنة GitHub (سحب / رفع / ربط المستودع)") {
            closeAllOverlays(); showGitHubSyncDialog()
        })
        projCard.addView(settingsRowButton("تصدير مشروع نظيف بصيغة ZIP للطلاب (مع فحص الملفات الحساسة)") {
            closeAllOverlays(); exportStudentZipFlow()
        })
        settingsContentCol.addView(projCard)

        val aiCard = createSettingsCard("مساعد الذكاء الاصطناعي • Gemini (BYOK)")
        val activeAiStatus = when {
            aiEndpoint.isNotBlank() && aiApiKey.isNotBlank() -> "Endpoint مخصص (${aiModel.ifBlank { "custom" }})"
            geminiAssistant.getApiKey().isNotBlank() -> "Gemini مفعّل (${geminiAssistant.getModel()})"
            else -> "غير مفعّل • الافتراضي: ${geminiAssistant.getModel()}"
        }
        aiCard.addView(settingsRowButton("حالة AI: $activeAiStatus") { showAiConfigDialog() })
        settingsContentCol.addView(aiCard)

        val aboutCard = createSettingsCard("نبذة عنا • Y-web")
        val aboutBody = TextView(this).apply {
            text = "التطبيق: Y-web (محرر ويب متكامل للطلاب)\n" +
                "الإصدار: yweb-$appVersion\n" +
                "الوضع: يدعم العمل التقليدي المحلي (Offline) ووضع API الاختياري.\n\n" +
                "للتواصل والاستفسار عبر البريد التالي:\n$supportEmail"
            setTextColor(colText)
            textSize = 12.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        val copyMailBtn = TextView(this).apply {
            text = "نسخ البريد الإلكتروني"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = pillDrawable(colAccent, 7)
            setOnClickListener {
                copyToClipboard("SupportEmail", supportEmail)
                toast("تم نسخ البريد الإلكتروني")
            }
        }
        aboutCard.addView(aboutBody)
        aboutCard.addView(copyMailBtn)
        settingsContentCol.addView(aboutCard)
    }

    // -------------------------------------------------------------------------
    // Optional AI / API Overlay (BYOK - Clean Offline Fallback)
    // -------------------------------------------------------------------------
    private fun buildAiOverlay(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colActivity)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "مساعد Gemini (AI)"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        }
        aiModelBadge = TextView(this).apply {
            text = if (aiEndpoint.isNotBlank()) "Custom API • ${aiModel.ifBlank { "model" }}" else "Gemini • ${geminiAssistant.getModel()}"
            setTextColor(colTeal)
            textSize = 10f
            typeface = Typeface.MONOSPACE
        }
        titleCol.addView(title)
        titleCol.addView(aiModelBadge)
        val clearBtn = miniActionBtn("مسح") {
            geminiAssistant.clearHistory()
            renderAiHistory()
            toast("تم مسح سجل المحادثة")
        }
        val cfgBtn = miniActionBtn("إعداد المفتاح") { showAiConfigDialog() }
        val closeBtn = miniActionBtn("✕") { closeAllOverlays() }
        head.addView(titleCol)
        head.addView(clearBtn)
        head.addView(cfgBtn)
        head.addView(closeBtn)

        aiOutputScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        aiOutputView = TextView(this).apply {
            setTextColor(colText)
            textSize = 12.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        aiOutputScroll.addView(aiOutputView)
        renderAiHistory()

        val ctxBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colTabInactive)
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        aiIncludeCodeCheck = CheckBox(this).apply {
            text = "إرفاق كود الملف النشط مع السؤال"
            isChecked = true
            setTextColor(colMuted)
            textSize = 11f
            buttonTintList = ColorStateList.valueOf(colAccent)
        }
        ctxBar.addView(aiIncludeCodeCheck)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colSidebar)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        aiPromptInput = EditText(this).apply {
            hint = "اكتب سؤالك البرمجي لـ Gemini..."
            setTextColor(colText)
            setHintTextColor(colMuted)
            textSize = 12.5f
            background = borderedDrawable(colBg, colBorder, 6)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        aiSendBtn = TextView(this).apply {
            text = "إرسال"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = pillDrawable(colAccent, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(6)
            }
            setOnClickListener { sendOptionalApiPrompt() }
        }
        bottom.addView(aiPromptInput)
        bottom.addView(aiSendBtn)

        container.addView(head)
        container.addView(aiOutputScroll)
        container.addView(ctxBar)
        container.addView(bottom)
        return container
    }

    // -------------------------------------------------------------------------
    // Workspace, Tabs, Explorer & Language Badges
    // -------------------------------------------------------------------------
    private fun refreshProjectWorkspace() {
        ensureProjectIdFile(projectRoot)
        localServer.setRoot(projectRoot)
        if (!localServer.isRunning) localServer.start(projectRoot)
        if (::previewWebView.isInitialized) {
            try { previewWebView.clearCache(true) } catch (_: Exception) {}
        }
        updateServerStatusLabel()
        updateProjectChip()
        explorerPathView.text = if (usingSharedWorkspace) "Download/YwebWorkspace/${projectRoot.name}" else projectRoot.name
        renderExplorer()

        tabs.clear()
        externalUriByTempPath.clear()
        cursorHistory.clear()
        cursorHistoryIdx = -1
        if (::externalFileBanner.isInitialized) externalFileBanner.visibility = View.GONE
        isExternalFileOpened = false
        externalSourceUri = null

        val prefNames = if (projectRoot.name.equals("YwebGuide", ignoreCase = true)) {
            listOf("index.html", "guide.css", "guide.js", "database-guide.md", "termux-commands.sh")
        } else {
            listOf("index.html", "index.php", "style.css", "app.js", "api.php")
        }
        val preferred = prefNames
            .map { File(projectRoot, it) }
            .filter { it.exists() && it.isFile }
        val toOpen = if (preferred.isNotEmpty()) {
            preferred
        } else {
            projectRoot.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }?.sortedBy { it.name }?.take(4).orEmpty()
        }

        for (f in toOpen) {
            val txt = try { f.readText() } catch (_: Exception) { "" }
            tabs.add(EditorTab(f, txt, dirty = false))
        }
        if (tabs.isNotEmpty()) {
            selectTab(0)
        } else {
            activeTabIndex = -1
            isProgrammaticEdit = true
            codeEditor.setText("")
            isProgrammaticEdit = false
            renderTabs()
        }
        updateUndoRedoButtons()
        runDiagnosticsAndSymbols()
    }

    private fun updateProjectChip() {
        val anyDirty = tabs.any { it.dirty }
        projChipBtn.text = if (anyDirty) "📂 ${projectRoot.name} ●" else "📂 ${projectRoot.name}"
    }

    private fun updateUndoRedoButtons() {
        if (!::undoBtn.isInitialized || !::redoBtn.isInitialized || !::codeEditor.isInitialized) return
        val canU = try { codeEditor.canUndo() } catch (_: Exception) { false }
        val canR = try { codeEditor.canRedo() } catch (_: Exception) { false }
        undoBtn.alpha = if (canU) 1f else 0.35f
        redoBtn.alpha = if (canR) 1f else 0.35f
    }

    private fun fileBadge(file: File): Pair<String, Int> {
        if (file.isDirectory) return "DIR" to 0xFFB89500.toInt()
        return when (file.extension.lowercase()) {
            "html", "htm" -> "HTML" to 0xFFE34C26.toInt()
            "css" -> "CSS" to 0xFF563D7C.toInt()
            "js", "mjs" -> "JS" to 0xFFB59B00.toInt()
            "ts" -> "TS" to 0xFF3178C6.toInt()
            "php" -> "PHP" to 0xFF4F5D95.toInt()
            "sql" -> "SQL" to 0xFF1F8A70.toInt()
            "json" -> "JSON" to 0xFF007ACC.toInt()
            "md" -> "MD" to 0xFF6E7681.toInt()
            "xml" -> "XML" to 0xFFD97706.toInt()
            else -> file.extension.uppercase().take(4).ifEmpty { "TXT" } to 0xFF555555.toInt()
        }
    }

    private fun renderTabs() {
        tabsRow.removeAllViews()
        tabs.forEachIndexed { idx, tab ->
            val isActive = idx == activeTabIndex
            val (badgeText, badgeColor) = fileBadge(tab.file)

            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(4), dp(6), dp(4))
                setBackgroundColor(if (isActive) colBg else colTabInactive)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    marginEnd = dp(1)
                }
                setOnClickListener { selectTab(idx) }
                setOnLongClickListener {
                    showFileActionsDialog(tab.file, idx)
                    true
                }
            }

            val badge = TextView(this).apply {
                text = badgeText
                setTextColor(Color.WHITE)
                textSize = 9f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(5), dp(1), dp(5), dp(1))
                background = pillDrawable(badgeColor, 4)
            }

            val nameView = TextView(this).apply {
                text = if (tab.dirty) " ${tab.file.name} ●" else " ${tab.file.name}"
                setTextColor(if (isActive) Color.WHITE else colMuted)
                textSize = 11.5f
                setPadding(dp(3), 0, dp(5), 0)
            }

            val closeX = TextView(this).apply {
                text = "×"
                setTextColor(colMuted)
                textSize = 14f
                setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener { closeTab(idx) }
            }

            item.addView(badge)
            item.addView(nameView)
            item.addView(closeX)
            tabsRow.addView(item)
        }
    }

    private fun renderExplorer() {
        explorerListCol.removeAllViews()
        val entries = collectExplorerEntries(projectRoot, 0)
        for ((file, depth) in entries) {
            val (badgeText, badgeColor) = fileBadge(file)
            val isActive = tabs.getOrNull(activeTabIndex)?.file?.canonicalPath == file.canonicalPath

            val isDir = file.isDirectory
            val isCollapsed = isDir && collapsedFolderPaths.contains(file.canonicalPath)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6 + depth * 12), dp(6), dp(6), dp(6))
                setBackgroundColor(if (isActive) 0xFF04395E.toInt() else Color.TRANSPARENT)
                setOnClickListener {
                    if (isDir) {
                        val key = file.canonicalPath
                        if (!collapsedFolderPaths.add(key)) {
                            collapsedFolderPaths.remove(key)
                        }
                        savePreferences()
                        renderExplorer()
                    } else {
                        openFileInTab(file)
                        if (autoHideExplorer) setExplorerVisible(false)
                    }
                }
                setOnLongClickListener {
                    val tabIdx = tabs.indexOfFirst { it.file.canonicalPath == file.canonicalPath }
                    showFileActionsDialog(file, tabIdx)
                    true
                }
            }

            if (isDir) {
                val arrow = TextView(this).apply {
                    text = if (isCollapsed) "▸" else "▾"
                    setTextColor(colMuted)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(14), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(3)
                    }
                }
                row.addView(arrow)
            } else {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(14), 1).apply {
                        marginEnd = dp(3)
                    }
                }
                row.addView(spacer)
            }

            val badge = TextView(this).apply {
                text = badgeText
                setTextColor(Color.WHITE)
                textSize = 9f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(5), dp(1), dp(5), dp(1))
                background = pillDrawable(badgeColor, 4)
            }

            val lbl = TextView(this).apply {
                text = " ${file.name}"
                setTextColor(if (isActive) Color.WHITE else colText)
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            row.addView(badge)
            row.addView(lbl)
            explorerListCol.addView(row)
        }
        updateCollapseAllButton()
    }

    private fun isBinaryOrPdfFile(file: File): Boolean {
        if (file.isDirectory) return false
        val ext = file.extension.lowercase()
        return ext in setOf(
            "pdf", "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico",
            "mp3", "wav", "ogg", "mp4", "mkv", "avi",
            "apk", "aab", "dex", "so", "exe", "dll", "class", "jar",
            "zip", "rar", "7z", "tar", "gz", "db", "sqlite", "sqlite3",
            "jks", "keystore", "ttf", "otf", "woff", "woff2"
        )
    }

    private fun collectExplorerEntries(dir: File, depth: Int): List<Pair<File, Int>> {
        val out = ArrayList<Pair<File, Int>>()
        val children = dir.listFiles()?.filter {
            it.name != ".yweb_trash" && it.name != ".git" && it.name != ".yweb_backups" && it.name != ".backups" && it.name != ".yweb_ws_id" && it.name != ".yweb_guide_ver" &&
                !(it.isDirectory && hiddenFolderPaths.contains(it.canonicalPath)) &&
                !isBinaryOrPdfFile(it)
        }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            ?: return out
        for (c in children) {
            out.add(c to depth)
            if (c.isDirectory && depth < 5 && !collapsedFolderPaths.contains(c.canonicalPath)) {
                out.addAll(collectExplorerEntries(c, depth + 1))
            }
        }
        return out
    }

    private fun openFileInTab(file: File) {
        val existingIdx = tabs.indexOfFirst { it.file.canonicalPath == file.canonicalPath }
        if (existingIdx >= 0) {
            selectTab(existingIdx)
            return
        }
        val content = try { file.readText() } catch (_: Exception) { "" }
        tabs.add(EditorTab(file, content, dirty = false))
        selectTab(tabs.lastIndex)
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        if (activeTabIndex in tabs.indices && activeTabIndex != index) {
            tabs[activeTabIndex].buffer = codeEditor.text.toString()
        }
        activeTabIndex = index
        val tab = tabs[index]
        val ext = tab.file.extension.lowercase()
        webLanguage.extension = ext

        isProgrammaticEdit = true
        codeEditor.setText(tab.buffer)
        // Re-attach the language so highlighting/completion refresh for the
        // new tab's extension (previously only the extension field changed,
        // leaving the previous file's language active after a tab switch).
        codeEditor.setEditorLanguage(webLanguage)
        isProgrammaticEdit = false

        val (badgeLabel, _) = fileBadge(tab.file)
        statusLangView.text = "$badgeLabel • UTF-8"
        updateExternalBannerForActiveTab()
        lastToolbarMode = ""
        lastChipContextKey = ""
        renderTabs()
        renderExplorer()
        updateContextToolbars()
        updateUndoRedoButtons()
        runDiagnosticsAndSymbols()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val tab = tabs[index]
        val performClose = {
            val removedPath = try { tab.file.canonicalPath } catch (_: Exception) { tab.file.absolutePath }
            externalUriByTempPath.remove(removedPath)
            tabs.removeAt(index)
            if (tabs.isEmpty()) {
                activeTabIndex = -1
                isProgrammaticEdit = true
                codeEditor.setText("")
                isProgrammaticEdit = false
                updateExternalBannerForActiveTab()
                renderTabs()
            } else {
                selectTab(index.coerceAtMost(tabs.lastIndex))
            }
            updateProjectChip()
            updateUndoRedoButtons()
        }
        if (tab.dirty) {
            showStyledConfirmDialog(
                title = "تعديلات غير محفوظة",
                message = "ملف «${tab.file.name}» يحتوي على تعديلات غير محفوظة. هل تريد حفظها قبل الإغلاق؟",
                positiveText = "حفظ وإغلاق",
                negativeText = "إغلاق بدون حفظ",
                neutralText = "إلغاء",
                onPositive = {
                    saveTab(index, silent = true)
                    performClose()
                },
                onNegative = { performClose() }
            )
        } else {
            performClose()
        }
    }

    private fun saveActiveTab(silent: Boolean) {
        if (activeTabIndex in tabs.indices) {
            tabs[activeTabIndex].buffer = codeEditor.text.toString()
            saveTab(activeTabIndex, silent)
        }
    }

    private fun saveTab(index: Int, silent: Boolean) {
        val tab = tabs.getOrNull(index) ?: return
        try {
            val canon = try { tab.file.canonicalPath } catch (_: Exception) { tab.file.absolutePath }
            val diskText = foldingManager.unfoldAllInText(canon, tab.buffer)
            tab.file.writeText(diskText)
            val extUri = externalUriByTempPath[canon]
            if (extUri != null) {
                try {
                    contentResolver.openOutputStream(extUri, "wt")?.use { out ->
                        out.write(diskText.toByteArray(Charsets.UTF_8))
                    }
                } catch (_: Exception) {
                    if (!silent) toast("تم الحفظ محلياً فقط — انسخه إلى YwebWorkspace لحفظ دائم")
                }
            }
            tab.dirty = false
            if (dbSyncManager.isDatabaseFile(tab.file)) {
                syncDatabaseFilesAndMaybeTermux(silent = true)
            }
            renderTabs()
            updateProjectChip()
            if (!silent) toast("تم حفظ ${tab.file.name}")
        } catch (e: Exception) {
            toast("فشل الحفظ: ${e.message}")
        }
    }

    private fun saveAllDirtyTabs(silent: Boolean) {
        if (activeTabIndex in tabs.indices) {
            tabs[activeTabIndex].buffer = codeEditor.text.toString()
        }
        var dbTouched = false
        tabs.forEachIndexed { idx, t ->
            if (t.dirty) {
                if (dbSyncManager.isDatabaseFile(t.file)) dbTouched = true
                saveTab(idx, silent = true)
            }
        }
        if (!dbTouched && ::dbSyncManager.isInitialized && ::projectRoot.isInitialized) {
            val res = dbSyncManager.syncProjectToCentralDb(projectRoot, workspaceBaseDir)
            if (res.copiedCount > 0) maybeAutoTriggerTermuxDbSync()
        }
        if (!silent) toast("تم حفظ كل الملفات المعدّلة")
    }

    // -------------------------------------------------------------------------
    // Smart Context Toolbar + Dynamic CSS Value Chips + Smart Tab Key
    // -------------------------------------------------------------------------
    private fun resolveEffectiveMode(): String {
        val ext = tabs.getOrNull(activeTabIndex)?.file?.extension?.lowercase() ?: "html"
        if (ext in setOf("css", "js", "mjs", "ts", "sql", "json")) return if (ext == "mjs" || ext == "ts") "js" else ext
        val full = codeEditor.text.toString()
        val offset = computeCursorOffset(full)
        val before = full.substring(0, offset.coerceIn(0, full.length))

        // Walk every <? ... ?> / <script> / <style> boundary before the cursor
        // and take the innermost open region. The old "last open vs last close"
        // check failed for PHP files whose text contains the literal strings
        // "<script" or "<style" inside PHP code (or a stray "?>" inside a PHP
        // string), which made HTML chips (class="", id="", href="") appear
        // inside pure PHP code. A PHP file with no open tag before the cursor
        // is treated as PHP (implicit open), matching the highlighter.
        var mode = if (ext == "php") "php" else "html"
        var i = 0
        val n = before.length
        while (i < n) {
            when {
                before.startsWith("<?xml", i, ignoreCase = true) -> i += 5
                before.startsWith("<?=", i) || before.startsWith("<?php", i, ignoreCase = true) ||
                    before.startsWith("<?", i) -> {
                    mode = "php"; i += 2
                }
                before.startsWith("?>", i) -> {
                    if (ext == "php") mode = "html" else mode = "html"; i += 2
                }
                before.startsWith("<script", i, ignoreCase = true) -> { mode = "js"; i += 7 }
                before.startsWith("</script>", i, ignoreCase = true) -> { mode = if (ext == "php") "php" else "html"; i += 9 }
                before.startsWith("<style", i, ignoreCase = true) -> { mode = "css"; i += 6 }
                before.startsWith("</style>", i, ignoreCase = true) -> { mode = if (ext == "php") "php" else "html"; i += 8 }
                else -> i++
            }
        }
        return mode
    }

    private fun currentLineBeforeCursor(): String {
        val ln = codeEditor.cursor.leftLine
        val col = codeEditor.cursor.leftColumn
        val lineStr = if (ln in 0 until codeEditor.text.lineCount) codeEditor.text.getLineString(ln) else ""
        return lineStr.substring(0, col.coerceIn(0, lineStr.length))
    }

    private fun updateContextToolbars() {
        val mode = resolveEffectiveMode()
        val lineBefore = currentLineBeforeCursor()

        val cssPropKey = if (mode == "css") {
            Regex("""([A-Za-z-]+)\s*:\s*[^;{}]*$""").find(lineBefore)?.groupValues?.get(1)?.lowercase() ?: ""
        } else ""
        val chipKey = "$mode|$cssPropKey"

        if (chipKey != lastChipContextKey || nextRow.childCount == 0) {
            lastChipContextKey = chipKey
            val nextItems = WebLanguage.getQuickChipsForContext(mode, lineBefore)
            nextRow.removeAllViews()
            for (snip in nextItems) {
                val chip = TextView(this).apply {
                    text = "⏭ $snip"
                    setTextColor(colTeal)
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                    background = borderedDrawable(colBg, colTeal, 5)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(5)
                    }
                    setOnClickListener { insertTextSmart(snip) }
                }
                nextRow.addView(chip)
            }
        }

        if (mode == lastToolbarMode && symRow.childCount > 0) return
        lastToolbarMode = mode

        val symItems = when (mode) {
            "css" -> listOf("{", "}", ":", ";", "#", ".", "@media", "flex", "grid", "var(--)", "!important")
            "js" -> listOf("(", ")", "{", "}", "[", "]", ";", "=>", "=", ".", "const ")
            "php" -> listOf("$", "->", "=>", "::", ";", "<?php ?>", "echo ", "\$_POST", "\$_GET", "??", "===", "!==", "prepare()", "json_encode()", "htmlspecialchars()")
            "sql" -> listOf("*", "=", ",", ";", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "JOIN")
            "json" -> listOf("{", "}", "[", "]", ":", ",", "\"", "true", "null")
            else -> listOf("<", ">", "/", "=", "\"", "'", "class=\"\"", "id=\"\"", "href=\"\"", "src=\"\"")
        }

        symRow.removeAllViews()
        val modePill = TextView(this).apply {
            text = mode.uppercase()
            setTextColor(Color.WHITE)
            textSize = 10.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = pillDrawable(colAccent, 5)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(5)
            }
        }
        val tabBtn = TextView(this).apply {
            text = "Tab"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = pillDrawable(0xFF4A4A4A.toInt(), 5)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(5)
            }
            setOnClickListener { handleSmartTabKey() }
        }
        symRow.addView(modePill)
        symRow.addView(tabBtn)

        for (sym in symItems) {
            val btn = TextView(this).apply {
                text = sym
                setTextColor(Color.WHITE)
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = pillDrawable(0xFF3C3C3C.toInt(), 5)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener { insertTextSmart(sym) }
            }
            symRow.addView(btn)
        }
    }

    private fun handleSmartTabKey() {
        try {
            val autoComp = codeEditor.getComponent(EditorAutoCompletion::class.java)
            if (autoComp.isShowing) {
                autoComp.select()
                return
            }
        } catch (_: Exception) {
        }

        if (codeEditor.cursor.isSelected) {
            val content = codeEditor.text
            val startLine = codeEditor.cursor.leftLine.coerceIn(0, content.lineCount - 1)
            val endLine = codeEditor.cursor.rightLine.coerceIn(startLine, content.lineCount - 1)
            val startColumn = codeEditor.cursor.leftColumn
            val endColumn = codeEditor.cursor.rightColumn
            val indent = " ".repeat(tabSize.coerceAtLeast(1))
            isProgrammaticEdit = true
            content.beginBatchEdit()
            try {
                for (line in endLine downTo startLine) {
                    content.replace(line, 0, line, 0, indent)
                }
            } finally {
                content.endBatchEdit()
                isProgrammaticEdit = false
            }
            codeEditor.setSelectionRegion(
                startLine, startColumn + indent.length,
                endLine, endColumn + indent.length
            )
            tabs.getOrNull(activeTabIndex)?.let {
                it.buffer = content.toString()
                it.dirty = true
            }
            renderTabs()
            updateProjectChip()
            updateUndoRedoButtons()
            return
        }

        val mode = resolveEffectiveMode()
        val ln = codeEditor.cursor.leftLine
        val col = codeEditor.cursor.leftColumn
        val lineStr = if (ln in 0 until codeEditor.text.lineCount) codeEditor.text.getLineString(ln) else ""
        val safeCol = col.coerceIn(0, lineStr.length)
        val before = lineStr.substring(0, safeCol)

        val inDoubleQuote = before.count { it == '"' } % 2 == 1
        val inSingleQuote = before.count { it == '\'' } % 2 == 1
        val inUnclosedTag = Regex("""<[A-Za-z0-9-]+[^>]*$""").containsMatchIn(before)

        if (mode == "html" && !inDoubleQuote && !inSingleQuote && !inUnclosedTag) {
            val m = Regex("""([A-Za-z][A-Za-z0-9-]*)$""").find(before)
            val tag = m?.groupValues?.get(1)?.lowercase()
            if (tag != null && (tag in WebLanguage.htmlVoidTags || tag in WebLanguage.htmlTags)) {
                val startCol = safeCol - tag.length
                val replacement = if (tag in WebLanguage.htmlVoidTags) "<$tag />" else "<$tag></$tag>"
                codeEditor.text.replace(ln, startCol, ln, safeCol, replacement)
                val targetCol = if (tag in WebLanguage.htmlVoidTags) startCol + replacement.length else startCol + tag.length + 2
                codeEditor.setSelection(ln, targetCol)
                return
            }
        }

        val spaces = " ".repeat(tabSize)
        codeEditor.insertText(spaces, spaces.length)
    }

    private fun insertTextSmart(txt: String) {
        val before = currentLineBeforeCursor()
        var finalTxt = txt
        if (before.endsWith(":") && !finalTxt.startsWith(" ") && finalTxt !in listOf(";", "{", "}")) {
            finalTxt = " $finalTxt"
        }
        val quoteIdx = finalTxt.indexOf("\"\"")
        val parenIdx = finalTxt.indexOf("()")
        val offset = when {
            quoteIdx >= 0 -> quoteIdx + 1
            parenIdx >= 0 -> parenIdx + 1
            else -> finalTxt.length
        }
        codeEditor.insertText(finalTxt, offset)
    }

    // -------------------------------------------------------------------------
    // Preview & Smart Termux PHP (:8000) Health Check
    // -------------------------------------------------------------------------
    private fun setPreviewChromeHidden(hidden: Boolean) {
        val vis = if (hidden) View.GONE else View.VISIBLE
        tabsScroll.visibility = vis
        nextScroll.visibility = vis
        symScroll.visibility = vis
        if (hidden) {
            problemsPanel.visibility = View.GONE
            explorerPanel.visibility = View.GONE
        }
    }

    private fun openPreviewOverlay() {
        saveAllDirtyTabs(silent = true)
        setPreviewChromeHidden(true)
        settingsOverlay.visibility = View.GONE
        aiOverlay.visibility = View.GONE
        previewOverlay.visibility = View.VISIBLE
        previewBaseScale = 0f
        previewCurrentScale = 0f
        previewZoomFactor = 1f
        previewZoomBadge.text = "100%"
        reloadPreviewCurrentTarget()
    }

    private fun openGuidePreview() {
        saveAllDirtyTabs(silent = true)
        setPreviewChromeHidden(true)
        settingsOverlay.visibility = View.GONE
        aiOverlay.visibility = View.GONE
        previewOverlay.visibility = View.VISIBLE
        previewBaseScale = 0f
        previewCurrentScale = 0f
        previewZoomFactor = 1f
        previewZoomBadge.text = "100%"
        val guideUrl = "file:///android_asset/yweb-guide-v2.html"
        previewUrlInput.setText(guideUrl)
        previewWebView.loadUrl(guideUrl)
    }

    private fun openSettingsOverlay() {
        populateSettingsCards()
        setExplorerVisible(false)
        previewOverlay.visibility = View.GONE
        aiOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.VISIBLE
    }

    private fun openAiOverlay() {
        setExplorerVisible(false)
        previewOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.GONE
        updateAiHeaderBadge()
        renderAiHistory()
        aiOverlay.visibility = View.VISIBLE
    }

    private fun closeAllOverlays() {
        previewOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.GONE
        aiOverlay.visibility = View.GONE
        setPreviewChromeHidden(false)
    }

    private fun reloadPreviewCurrentTarget() {
        saveAllDirtyTabs(silent = true)
        clearConsoleSession()
        ensureProjectIdFile(projectRoot)
        localServer.setRoot(projectRoot)
        try { previewWebView.clearCache(true) } catch (_: Exception) {}

        val activeFile = tabs.getOrNull(activeTabIndex)?.file
        val rootCanon = projectRoot.canonicalPath

        if (activeFile != null && !activeFile.canonicalPath.startsWith(rootCanon + File.separator) &&
            activeFile.canonicalPath != rootCanon && activeFile.exists()
        ) {
            val ext = activeFile.extension.lowercase()
            appendConsole("INFO", "External File: ${activeFile.name}")
            if (ext == "html" || ext == "htm") {
                val extUrl = "file://${activeFile.absolutePath}"
                previewUrlInput.setText(extUrl)
                previewWebView.loadUrl(extUrl)
                return
            }
            if (ext == "php") {
                toast("انسخ ملف PHP إلى YwebWorkspace لتنفيذه عبر Termux")
            }
        }

        val relEntry = resolvePreviewEntryRelativePath(activeFile)
        appendConsole("INFO", "Project: ${projectRoot.name} | Entry: $relEntry")

        when (serverMode) {
            "termux" -> {
                val (cleanBase, host, port) = parseTermuxEndpoint()
                val targetUrl = "$cleanBase/$relEntry"
                val expectedId = projectWorkspaceId(projectRoot)
                previewUrlInput.setText(targetUrl)
                ioExecutor.execute {
                    val reachable = LocalProjectServer.isTcpPortReachable(host, port, 700)
                    val remoteId = if (reachable) fetchTextUrl("$cleanBase/.yweb_ws_id", 700)?.trim() else null
                    uiHandler.post {
                        when {
                            reachable && remoteId == expectedId -> {
                                appendConsole("INFO", "Termux PHP متصل بالمشروع الصحيح (${projectRoot.name}) على $host:$port")
                                updateServerStatusLabel()
                                previewUrlInput.setText(targetUrl)
                                previewWebView.loadUrl(targetUrl)
                            }
                            reachable -> {
                                appendConsole("WARN", "تنبيه: خادم Termux على $host:$port يخدم مجلداً آخر وليس «${projectRoot.name}»!")
                                toast("خادم Termux يخدم مشروعاً آخر — اضغط تشغيل للمشروع الحالي")
                                if (!relEntry.lowercase().endsWith(".php")) {
                                    if (!localServer.isRunning && !localServer.start(projectRoot)) {
                                        appendConsole("ERR", "تعذّر بدء الخادم المحلي البديل.")
                                        return@post
                                    }
                                    val fallbackUrl = "${localServer.baseUrl}/$relEntry"
                                    statusSrvView.text = "Local :${localServer.port}"
                                    previewUrlInput.setText(fallbackUrl)
                                    previewWebView.loadUrl(fallbackUrl)
                                }
                                showStyledConfirmDialog(
                                    title = "خادم Termux يخدم مشروعاً مختلفاً",
                                    message = "الخادم الشغال حالياً على $host:$port لا يخدم مجلد «${projectRoot.name}»، لذلك ظهر لك ملف آخر.\nهل تريد إعادة تشغيل خادم Termux PHP على المشروع الحالي؟",
                                    positiveText = "تشغيل على ${projectRoot.name}",
                                    negativeText = "لاحقاً",
                                    onPositive = { restartTermuxServerForCurrentProject() }
                                )
                            }
                            else -> {
                                appendConsole("WARN", "Termux PHP غير متاح على $host:$port؛ سيتم استخدام الخادم المحلي المدمج.")
                                if (!localServer.isRunning && !localServer.start(projectRoot)) {
                                    appendConsole("ERR", "تعذّر بدء الخادم المحلي البديل.")
                                    return@post
                                }
                                if (relEntry.lowercase().endsWith(".php")) {
                                    appendConsole("WARN", "الخادم المحلي لا ينفّذ PHP؛ اضغط زر Termux لتشغيل هذا المشروع.")
                                }
                                val fallbackUrl = "${localServer.baseUrl}/$relEntry"
                                statusSrvView.text = "Fallback :${localServer.port}"
                                previewUrlInput.setText(fallbackUrl)
                                previewWebView.loadUrl(fallbackUrl)
                            }
                        }
                    }
                }
            }
            "custom" -> {
                val cleanBase = customUrl.trim().trimEnd('/')
                if (cleanBase.isEmpty()) {
                    toast("أدخل رابطاً مخصصاً أولاً أو اختر الخادم المحلي المدمج")
                    showServerSettingsDialog()
                    return
                }
                val targetUrl = "$cleanBase/$relEntry"
                previewUrlInput.setText(targetUrl)
                previewWebView.loadUrl(targetUrl)
            }
            else -> {
                if (!localServer.isRunning) {
                    val ok = localServer.start(projectRoot)
                    if (!ok) {
                        appendConsole("ERR", "فشل بدء الخادم المحلي المدمج")
                        return
                    }
                }
                updateServerStatusLabel()
                if (relEntry.lowercase().endsWith(".php")) {
                    appendConsole("WARN", "الخادم المدمج لا ينفّذ أكواد PHP — اضغط «Termux» أو «⚙ خادم» واختر Termux PHP.")
                }
                val targetUrl = "${localServer.baseUrl}/$relEntry"
                previewUrlInput.setText(targetUrl)
                previewWebView.loadUrl(targetUrl)
            }
        }
    }

    private fun clearConsoleSession() {
        val sid = consoleSessionCounter.incrementAndGet()
        consoleText.text = "[Console • Session #$sid]"
    }

    private fun appendConsole(tag: String, msg: String) {
        val cur = consoleText.text.toString()
        val next = "$cur\n[$tag] $msg"
        consoleText.text = if (next.length > 8000) next.takeLast(6000) else next
        consoleScroll.post { consoleScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toggleConsoleCollapse() {
        consoleCollapsed = !consoleCollapsed
        consoleScroll.visibility = if (consoleCollapsed) View.GONE else View.VISIBLE
        consoleToggleBtn.text = if (consoleCollapsed) "▴" else "▾"
    }

    private fun copyTermuxPhpCommand() {
        val (_, host, port) = parseTermuxEndpoint()
        ensureProjectIdFile(projectRoot)
        val cmd = gitSyncManager.buildPhpServerCommand(projectRoot, host, port, startMariaDb = false)
        copyToClipboard("TermuxPHP", cmd)
        toast("تم نسخ أمر تشغيل Termux PHP للمشروع ${projectRoot.name}")
    }

    private fun updateServerStatusLabel() {
        statusSrvView.text = when (serverMode) {
            "termux" -> "PHP: Termux"
            "custom" -> "Server: Custom"
            else -> "Server: :${localServer.port}"
        }
    }

    // -------------------------------------------------------------------------
    // Styled Dark+ Dialogs (VS Code Aesthetic — Clean RTL Arabic / LTR English)
    // -------------------------------------------------------------------------
    private fun createDialogShell(title: String, subtitle: String? = null): Triple<LinearLayout, TextView, AlertDialog> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = borderedDrawable(colSidebar, colBorder, 16)
            setPadding(dp(1), dp(1), dp(1), dp(1))
            clipToPadding = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = topRoundedDrawable(colDialogHead, 15)
            setPadding(dp(16), dp(12), dp(12), dp(12))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleTv = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            textDirection = View.TEXT_DIRECTION_RTL
        }
        titleCol.addView(titleTv)

        if (!subtitle.isNullOrBlank()) {
            val subTv = TextView(this).apply {
                text = subtitle
                setTextColor(colTeal)
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START
                maxLines = if (subtitle.contains("\n")) 4 else 1
                ellipsize = if (subtitle.contains("\n")) TextUtils.TruncateAt.END else TextUtils.TruncateAt.MIDDLE
                setPadding(0, dp(2), 0, 0)
            }
            titleCol.addView(subTv)
        }

        val closeTv = TextView(this).apply {
            text = "✕"
            setTextColor(colMuted)
            textSize = 14f
            gravity = Gravity.CENTER
            background = pillDrawable(0xFF3A3A3D.toInt(), 14)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                marginStart = dp(8)
            }
        }

        header.addView(titleCol)
        header.addView(closeTv)

        val divider = View(this).apply {
            setBackgroundColor(colBorder)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        }

        card.addView(header)
        card.addView(divider)

        val dialog = AlertDialog.Builder(this)
            .setView(card)
            .create()
        closeTv.setOnClickListener { dialog.dismiss() }
        return Triple(card, closeTv, dialog)
    }

    private fun presentDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        val width = (resources.displayMetrics.widthPixels * 0.92).toInt()
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun selectableRowBg(destructive: Boolean = false): StateListDrawable {
        val normal = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
        }
        val pressed = GradientDrawable().apply {
            setColor(if (destructive) 0x33F48771 else 0x33007ACC)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun showStyledMenuDialog(
        title: String,
        subtitle: String? = null,
        items: List<DialogOption>,
        footerText: String? = null,
        footerDestructive: Boolean = false,
        onFooter: (() -> Unit)? = null,
        onSelect: (Int) -> Unit
    ) {
        val (card, _, dialog) = createDialogShell(title, subtitle)

        val maxListPx = (resources.displayMetrics.heightPixels * 0.62).toInt()
        val scroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val capped = View.MeasureSpec.makeMeasureSpec(maxListPx, View.MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, capped)
            }
        }
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }

        items.forEachIndexed { idx, opt ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = selectableRowBg(opt.destructive)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener {
                    dialog.dismiss()
                    onSelect(idx)
                }
            }

            val isAsciiBadge = opt.icon.isNotEmpty() && opt.icon.all { it.code < 128 && (it.isLetterOrDigit() || it in "/*#") } && opt.icon.length >= 2
            val iconBox = TextView(this).apply {
                text = opt.icon
                textSize = if (isAsciiBadge) 8.5f else 14.5f
                setTextColor(Color.WHITE)
                setTypeface(null, if (isAsciiBadge) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                val bgCol = opt.badgeColor ?: if (opt.destructive) 0xFF4A2525.toInt() else colBg
                val strokeCol = if (opt.destructive) 0xFF7A3535.toInt() else colBorder
                background = borderedDrawable(bgCol, strokeCol, 9)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(12)
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val lblTv = TextView(this).apply {
                text = opt.title
                setTextColor(if (opt.destructive) colRed else Color.WHITE)
                textSize = 13f
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = Gravity.START
            }
            textCol.addView(lblTv)

            if (opt.subtitle.isNotBlank()) {
                val subTv = TextView(this).apply {
                    text = opt.subtitle
                    setTextColor(if (opt.destructive) 0xFFD99A8E.toInt() else colMuted)
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                    textDirection = View.TEXT_DIRECTION_LTR
                    gravity = Gravity.START
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(2), 0, 0)
                }
                textCol.addView(subTv)
            }

            val chevron = TextView(this).apply {
                text = "‹"
                setTextColor(0xFF666A70.toInt())
                textSize = 18f
                setPadding(dp(6), 0, dp(2), 0)
            }

            row.addView(iconBox)
            row.addView(textCol)
            row.addView(chevron)
            listCol.addView(row)

            if (idx < items.lastIndex) {
                listCol.addView(View(this).apply {
                    setBackgroundColor(colDivider)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                        marginStart = dp(60)
                        marginEnd = dp(14)
                    }
                })
            }
        }

        scroll.addView(listCol)
        card.addView(scroll)

        if (!footerText.isNullOrBlank() && onFooter != null) {
            card.addView(View(this).apply {
                setBackgroundColor(colBorder)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            })
            val footerBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            val footBtn = dialogActionButton(
                footerText,
                if (footerDestructive) colDangerBg else colTabInactive,
                if (footerDestructive) null else colBorder
            ) {
                dialog.dismiss()
                onFooter()
            }
            footerBar.addView(footBtn)
            card.addView(footerBar)
        }

        presentDialog(dialog)
    }

    private fun showStyledConfirmDialog(
        title: String,
        message: String,
        positiveText: String,
        negativeText: String? = "إلغاء",
        neutralText: String? = null,
        destructive: Boolean = false,
        onPositive: () -> Unit,
        onNegative: (() -> Unit)? = null
    ) {
        val (card, _, dialog) = createDialogShell(title)

        val msgTv = TextView(this).apply {
            text = message
            setTextColor(colText)
            textSize = 12.5f
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.addView(msgTv)

        card.addView(View(this).apply {
            setBackgroundColor(colBorder)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        })

        val btnBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        if (!neutralText.isNullOrBlank()) {
            val nBtn = TextView(this).apply {
                text = neutralText
                setTextColor(colMuted)
                textSize = 12f
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setOnClickListener { dialog.dismiss() }
            }
            btnBar.addView(nBtn)
            btnBar.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })
        }

        if (!negativeText.isNullOrBlank()) {
            val negBtn = dialogActionButton(negativeText, colTabInactive, colBorder) {
                dialog.dismiss()
                onNegative?.invoke()
            }
            (negBtn.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
            btnBar.addView(negBtn)
        }

        val posBtn = dialogActionButton(positiveText, if (destructive) colDangerBg else colAccent, null) {
            dialog.dismiss()
            onPositive()
        }
        btnBar.addView(posBtn)
        card.addView(btnBar)
        presentDialog(dialog)
    }

    private fun showStyledInputDialog(
        title: String,
        subtitle: String? = null,
        fields: List<DialogField>,
        checkLabel: String? = null,
        positiveText: String = "حفظ",
        negativeText: String = "إلغاء",
        onSubmit: (values: List<String>, checked: Boolean) -> Unit
    ) {
        val (card, _, dialog) = createDialogShell(title, subtitle)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        val inputs = ArrayList<EditText>()
        for (f in fields) {
            val lbl = TextView(this).apply {
                text = f.label
                setTextColor(colTeal)
                textSize = 11.5f
                textDirection = View.TEXT_DIRECTION_RTL
                setPadding(0, dp(4), 0, dp(4))
            }
            val et = EditText(this).apply {
                hint = f.hint
                setText(f.initial)
                setTextColor(Color.WHITE)
                setHintTextColor(0xFF6E7681.toInt())
                textSize = 13f
                inputType = f.inputType
                isSingleLine = true
                if (f.isLtr) {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    textDirection = View.TEXT_DIRECTION_LTR
                    typeface = Typeface.MONOSPACE
                } else {
                    textDirection = View.TEXT_DIRECTION_RTL
                }
                background = borderedDrawable(colBg, colBorder, 8)
                setPadding(dp(10), dp(9), dp(10), dp(9))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            body.addView(lbl)
            body.addView(et)
            inputs.add(et)
        }

        var checkBox: CheckBox? = null
        if (!checkLabel.isNullOrBlank()) {
            checkBox = CheckBox(this).apply {
                text = checkLabel
                setTextColor(colText)
                textSize = 12f
                buttonTintList = ColorStateList.valueOf(colAccent)
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            body.addView(checkBox)
        }

        card.addView(body)
        card.addView(View(this).apply {
            setBackgroundColor(colBorder)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        })

        val btnBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val negBtn = dialogActionButton(negativeText, colTabInactive, colBorder) { dialog.dismiss() }
        (negBtn.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        val posBtn = dialogActionButton(positiveText, colAccent, null) {
            val vals = inputs.map { it.text.toString() }
            val chk = checkBox?.isChecked == true
            dialog.dismiss()
            onSubmit(vals, chk)
        }
        btnBar.addView(negBtn)
        btnBar.addView(posBtn)
        card.addView(btnBar)
        presentDialog(dialog)
    }

    private fun dialogActionButton(label: String, fill: Int, stroke: Int?, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = if (stroke != null) borderedDrawable(fill, stroke, 8) else pillDrawable(fill, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { onClick() }
        }
    }

    // -------------------------------------------------------------------------
    // File Actions (Long-Press Top File Name / Explorer)
    // -------------------------------------------------------------------------
    private fun showFileActionsDialog(file: File, tabIndex: Int) {
        val relPath = if (file.canonicalPath.startsWith(projectRoot.canonicalPath)) {
            file.canonicalPath.removePrefix(projectRoot.canonicalPath).trimStart('/', '\\').replace('\\', '/')
        } else {
            file.name
        }

        if (file.isDirectory) {
            val dirOpts = listOf(
                DialogOption("✏️", "إعادة تسمية المجلد", "Rename folder"),
                DialogOption("🙈", "إخفاء المجلد من المستكشف", "Hide folder (restore via 👁)"),
                DialogOption("📂", "نقل المجلد", "Move folder"),
                DialogOption("📋", "نسخ المسار النسبي", relPath),
                DialogOption("📍", "نسخ المسار الكامل", file.absolutePath),
                DialogOption("🗑", "نقل إلى سلة المحذوفات", "Move to trash"),
                DialogOption("⛔", "حذف نهائي (مع تأكيد)", "Permanent delete", destructive = true)
            )
            showStyledMenuDialog(
                title = file.name,
                subtitle = relPath,
                items = dirOpts
            ) { which ->
                when (which) {
                    0 -> showRenameFileDialog(file, -1)
                    1 -> {
                        hiddenFolderPaths.add(file.canonicalPath)
                        savePreferences()
                        renderExplorer()
                        toast("تم إخفاء «${file.name}» (استعده من 👁)")
                    }
                    2 -> showMoveFileDialog(file, -1)
                    3 -> { copyToClipboard("RelativePath", relPath); toast("تم نسخ المسار النسبي") }
                    4 -> { copyToClipboard("FullPath", file.absolutePath); toast("تم نسخ المسار الكامل") }
                    5 -> moveFileToTrash(file, -1)
                    6 -> confirmPermanentDelete(file, -1)
                }
            }
            return
        }

        val options = listOf(
            DialogOption("✏️", "إعادة تسمية", "Rename"),
            DialogOption("📂", "نقل إلى مجلد", "Move to folder"),
            DialogOption("🗑", "نقل إلى سلة المحذوفات", "Move to trash"),
            DialogOption("⛔", "حذف نهائي (مع تأكيد)", "Permanent delete", destructive = true),
            DialogOption("▶", "معاينة مباشرة", "Open live preview"),
            DialogOption("↗", "عرض في مدير ملفات آخر", "Open externally via FileProvider"),
            DialogOption("📋", "نسخ المسار النسبي", relPath),
            DialogOption("📍", "نسخ المسار الكامل", file.absolutePath),
            DialogOption("↻", "إعادة تحميل من القرص", "Reload from disk"),
            DialogOption("×", "إغلاق التبويب", "Close editor tab")
        )

        showStyledMenuDialog(
            title = file.name,
            subtitle = relPath,
            items = options
        ) { which ->
            when (which) {
                0 -> showRenameFileDialog(file, tabIndex)
                1 -> showMoveFileDialog(file, tabIndex)
                2 -> moveFileToTrash(file, tabIndex)
                3 -> confirmPermanentDelete(file, tabIndex)
                4 -> {
                    openFileInTab(file)
                    openPreviewOverlay()
                }
                5 -> openFileExternally(file)
                6 -> {
                    copyToClipboard("RelativePath", relPath)
                    toast("تم نسخ المسار النسبي")
                }
                7 -> {
                    copyToClipboard("FullPath", file.absolutePath)
                    toast("تم نسخ المسار الكامل")
                }
                8 -> if (tabIndex in tabs.indices) reloadTabFromDisk(tabIndex)
                9 -> if (tabIndex in tabs.indices) closeTab(tabIndex)
            }
        }
    }

    private fun showRenameFileDialog(file: File, tabIndex: Int) {
        showStyledInputDialog(
            title = "إعادة تسمية",
            subtitle = file.name,
            fields = listOf(DialogField("الاسم الجديد", "example.php", initial = file.name, isLtr = true)),
            positiveText = "حفظ"
        ) { vals, _ ->
            val newName = vals[0].trim()
            if (newName.isEmpty() || newName.contains("/") || newName.contains("\\")) {
                toast("اسم غير صالح")
                return@showStyledInputDialog
            }
            val target = File(file.parentFile ?: projectRoot, newName)
            if (target.exists()) {
                toast("يوجد ملف بنفس الاسم")
                return@showStyledInputDialog
            }
            val oldCanon = file.canonicalPath
            if (file.renameTo(target)) {
                if (target.isDirectory) {
                    val prefix = oldCanon + File.separator
                    tabs.forEach { t ->
                        val tc = t.file.canonicalPath
                        if (tc.startsWith(prefix)) {
                            t.file = File(target, tc.removePrefix(prefix))
                        }
                    }
                } else if (tabIndex in tabs.indices) {
                    tabs[tabIndex].file = target
                    if (tabIndex == activeTabIndex) {
                        webLanguage.extension = target.extension.lowercase()
                        val (lbl, _) = fileBadge(target)
                        statusLangView.text = "$lbl • UTF-8"
                        codeEditor.setEditorLanguage(webLanguage)
                    }
                }
                renderTabs()
                renderExplorer()
                runDiagnosticsAndSymbols()
                toast("تمت إعادة التسمية إلى $newName")
            } else {
                toast("تعذرت إعادة التسمية")
            }
        }
    }

    private fun showMoveFileDialog(file: File, tabIndex: Int) {
        val dirs = mutableListOf(projectRoot)
        projectRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.let { dirs.addAll(it) }
        val options = dirs.map {
            if (it.canonicalPath == projectRoot.canonicalPath) {
                DialogOption("DIR", "جذر المشروع", "/", badgeColor = 0xFFB89500.toInt())
            } else {
                DialogOption("DIR", it.name, "/${it.name}", badgeColor = 0xFFB89500.toInt())
            }
        }

        showStyledMenuDialog(
            title = "نقل الملف",
            subtitle = file.name,
            items = options
        ) { which ->
            val destDir = dirs[which]
            val dest = File(destDir, file.name)
            val oldCanon = file.canonicalPath
            if (dest.canonicalPath == oldCanon) return@showStyledMenuDialog
            if (file.isDirectory && destDir.canonicalPath.startsWith(oldCanon + File.separator)) {
                toast("لا يمكن نقل المجلد داخل نفسه")
                return@showStyledMenuDialog
            }
            if (dest.exists()) {
                toast("يوجد ملف بنفس الاسم في المجلد الهدف")
                return@showStyledMenuDialog
            }
            if (file.renameTo(dest)) {
                if (dest.isDirectory) {
                    val prefix = oldCanon + File.separator
                    tabs.forEach { t ->
                        val tc = t.file.canonicalPath
                        if (tc.startsWith(prefix)) {
                            t.file = File(dest, tc.removePrefix(prefix))
                        }
                    }
                } else if (tabIndex in tabs.indices) {
                    tabs[tabIndex].file = dest
                }
                renderTabs()
                renderExplorer()
                runDiagnosticsAndSymbols()
                toast("تم النقل إلى ${destDir.name}")
            } else {
                toast("فشل النقل")
            }
        }
    }

    private fun moveFileToTrash(file: File, tabIndex: Int) {
        val trashDir = File(projectRoot, ".yweb_trash").apply { mkdirs() }
        val dest = File(trashDir, "${System.currentTimeMillis()}_${file.name}")
        val oldCanon = file.canonicalPath
        if (file.renameTo(dest)) {
            closeTabsMatchingPath(oldCanon, isDir = dest.isDirectory)
            renderExplorer()
            runDiagnosticsAndSymbols()
            toast("تم نقل ${file.name} إلى سلة المحذوفات")
        } else {
            toast("تعذّر النقل إلى سلة المحذوفات")
        }
    }

    private fun confirmPermanentDelete(file: File, tabIndex: Int) {
        showStyledConfirmDialog(
            title = "تأكيد الحذف النهائي",
            message = "هل أنت متأكد من حذف «${file.name}» نهائياً؟ لا يمكن التراجع عن هذا الإجراء.",
            positiveText = "حذف نهائي",
            negativeText = "إلغاء",
            destructive = true,
            onPositive = {
                val oldCanon = file.canonicalPath
                val wasDir = file.isDirectory
                val ok = if (wasDir) file.deleteRecursively() else file.delete()
                if (ok) {
                    closeTabsMatchingPath(oldCanon, isDir = wasDir)
                    renderExplorer()
                    runDiagnosticsAndSymbols()
                    toast("تم حذف ${file.name} نهائياً")
                } else {
                    toast("فشل الحذف")
                }
            }
        )
    }

    private fun showTrashDialog() {
        val trashDir = File(projectRoot, ".yweb_trash")
        val items = trashDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (items.isEmpty()) {
            toast("سلة المحذوفات فارغة")
            return
        }
        val opts = items.map {
            val origName = it.name.substringAfter("_", it.name)
            val (badge, bCol) = fileBadge(File(origName))
            DialogOption(badge, "استرجاع: $origName", origName, badgeColor = bCol)
        }
        showStyledMenuDialog(
            title = "سلة المحذوفات",
            subtitle = "${items.size} items",
            items = opts,
            footerText = "إفراغ السلة",
            footerDestructive = true,
            onFooter = {
                trashDir.deleteRecursively()
                toast("تم إفراغ سلة المحذوفات")
            }
        ) { which ->
            val trashed = items[which]
            val restoredName = trashed.name.substringAfter("_", trashed.name)
            val dest = File(projectRoot, restoredName)
            if (trashed.renameTo(dest)) {
                renderExplorer()
                openFileInTab(dest)
                toast("تم استرجاع $restoredName")
            }
        }
    }

    private fun reloadTabFromDisk(tabIndex: Int) {
        val tab = tabs.getOrNull(tabIndex) ?: return
        val doReload = {
            val content = try { tab.file.readText() } catch (_: Exception) { "" }
            tab.buffer = content
            tab.dirty = false
            foldingManager.clearAndUnfold(tab.file.canonicalPath, content)
            if (tabIndex == activeTabIndex) {
                isProgrammaticEdit = true
                codeEditor.setText(content)
                isProgrammaticEdit = false
            }
            renderTabs()
            updateProjectChip()
            updateUndoRedoButtons()
            toast("تمت إعادة التحميل من القرص")
        }
        if (tab.dirty) {
            showStyledConfirmDialog(
                title = "إعادة تحميل الملف",
                message = "سيتم تجاهل التعديلات غير المحفوظة في «${tab.file.name}». هل تريد المتابعة؟",
                positiveText = "إعادة تحميل",
                negativeText = "إلغاء",
                destructive = true,
                onPositive = { doReload() }
            )
        } else {
            doReload()
        }
    }

    private fun openFileExternally(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val mime = when (file.extension.lowercase()) {
                "html", "htm" -> "text/html"
                "css" -> "text/css"
                "js" -> "application/javascript"
                "json" -> "application/json"
                "zip" -> "application/zip"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                else -> "text/plain"
            }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivity(Intent.createChooser(viewIntent, "عرض في مدير ملفات أو تطبيق آخر"))
            } catch (_: Exception) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(sendIntent, "مشاركة / فتح الملف"))
            }
        } catch (e: Exception) {
            toast("تعذّر فتح الملف خارجياً: ${e.message}")
        }
    }

    // -------------------------------------------------------------------------
    // SAF Import (OpenDocument & OpenDocumentTree)
    // -------------------------------------------------------------------------
    private fun showSafImportDialog() {
        showStyledMenuDialog(
            title = "استيراد عبر مدير ملفات النظام",
            subtitle = "Storage Access Framework (SAF)",
            items = listOf(
                DialogOption("📄", "استيراد ملف واحد", "OpenDocument"),
                DialogOption("📁", "استيراد مجلد مشروع كامل", "OpenDocumentTree")
            )
        ) { which ->
            if (which == 0) openDocumentLauncher.launch(arrayOf("*/*"))
            else openTreeLauncher.launch(null)
        }
    }

    private fun importDocumentUri(uri: Uri) {
        try {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            var displayName = "imported_${System.currentTimeMillis()}.txt"
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) {
                    displayName = c.getString(idx) ?: displayName
                }
            }
            val target = File(projectRoot, displayName)
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            renderExplorer()
            openFileInTab(target)
            runDiagnosticsAndSymbols()
            toast("تم استيراد $displayName")
        } catch (e: Exception) {
            toast("فشل الاستيراد: ${e.message}")
        }
    }

    private fun importTreeUri(treeUri: Uri) {
        try {
            try {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val docTree = DocumentFile.fromTreeUri(this, treeUri) ?: return
            val folderName = (docTree.name ?: "ImportedProject").replace(Regex("""[^\w\-.]"""), "_")
            val destProject = File(workspaceBaseDir, folderName).apply { mkdirs() }
            copyDocumentTree(docTree, destProject)
            projectRoot = destProject
            savePreferences()
            refreshProjectWorkspace()
            toast("تم استيراد المشروع: $folderName")
        } catch (e: Exception) {
            toast("فشل استيراد المجلد: ${e.message}")
        }
    }

    private fun copyDocumentTree(source: DocumentFile, destDir: File) {
        for (child in source.listFiles()) {
            val name = child.name ?: continue
            if (name == ".git" || name == "node_modules") continue
            if (child.isDirectory) {
                val sub = File(destDir, name).apply { mkdirs() }
                copyDocumentTree(child, sub)
            } else if (child.isFile) {
                val outFile = File(destDir, name)
                contentResolver.openInputStream(child.uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // VS Code Editing Tools (Undo/Redo restored to main toolbar)
    // -------------------------------------------------------------------------
    private fun showEditorToolsMenu() {
        val opts = listOf(
            DialogOption("🔎", "بحث واستبدال", "Find & Replace"),
            DialogOption("⌘", "تحديد التكرار التالي", "Select Next Occurrence"),
            DialogOption("#", "الانتقال إلى سطر", "Go to Line"),
            DialogOption("≡", "هيكل الملف / الرموز", "Outline Symbols"),
            DialogOption("🔖", "إضافة / إزالة علامة مرجعية هنا", "Toggle Bookmark"),
            DialogOption("📑", "قائمة العلامات المرجعية", "View Bookmarks"),
            DialogOption("🔗", "ربط مكتبة أو ملف محلي", "Link local CSS / JS / PHP")
        )
        showStyledMenuDialog(
            title = "أدوات المحرر",
            subtitle = tabs.getOrNull(activeTabIndex)?.file?.name,
            items = opts
        ) { which ->
            when (which) {
                0 -> showFindReplaceDialog()
                1 -> selectNextOccurrence()
                2 -> showGoToLineDialog()
                3 -> showOutlineDialog()
                4 -> toggleBookmarkAtCursor()
                5 -> showBookmarksDialog()
                6 -> showLinkLocalLibraryDialog()
            }
        }
    }

    private fun showFoldMenuDialog() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val count = foldingManager.foldCount(tab.file.canonicalPath)
        val opts = listOf(
            DialogOption("⊟", "طي / فتح الكتلة أو التعليق عند المؤشر", "Toggle fold at cursor"),
            DialogOption("/*", "طي جميع التعليقات متعددة الأسطر", "Fold /* */ and <!-- -->"),
            DialogOption("⊞", "فتح جميع الكتل المطوية", "Unfold all ($count active)")
        )
        showStyledMenuDialog(
            title = "طي الكتل والتعليقات",
            subtitle = "Code Folding",
            items = opts
        ) { which ->
            val path = tab.file.canonicalPath
            val cur = codeEditor.text.toString()
            when (which) {
                0 -> {
                    val ln = codeEditor.cursor.leftLine
                    val res = foldingManager.foldAtLine(path, cur, ln, tab.file.extension.lowercase())
                    if (res != null) {
                        replaceEditorTextPreservingUndo(res.first)
                        toast(res.second)
                    } else {
                        toast("لا توجد كتلة أو تعليق قابل للطي عند هذا السطر")
                    }
                }
                1 -> {
                    val (updated, n) = foldingManager.foldAllComments(path, cur)
                    if (n > 0) {
                        replaceEditorTextPreservingUndo(updated)
                        toast("تم طي $n تعليق متعدد الأسطر")
                    } else {
                        toast("لا توجد تعليقات متعددة الأسطر لطيّها")
                    }
                }
                2 -> {
                    val expanded = foldingManager.clearAndUnfold(path, cur)
                    replaceEditorTextPreservingUndo(expanded)
                    toast("تم فتح جميع الكتل المطوية")
                }
            }
        }
    }

    private fun showGlobalSearchDialog() {
        showStyledInputDialog(
            title = "بحث شامل في المشروع",
            subtitle = projectRoot.name,
            fields = listOf(DialogField("كلمة أو دالة للبحث عنها", "Search text...", isLtr = true)),
            positiveText = "بحث"
        ) { vals, _ ->
            val query = vals[0].trim()
            if (query.isEmpty()) return@showStyledInputDialog
            val matches = ArrayList<Triple<File, Int, String>>()
            searchRecursive(projectRoot, query, matches)
            if (matches.isEmpty()) {
                toast("لا توجد نتائج لـ «$query»")
                return@showStyledInputDialog
            }
            val shown = matches.take(35)
            val opts = shown.map { (f, ln, txt) ->
                val (badge, bCol) = fileBadge(f)
                DialogOption(badge, "${f.name} — سطر $ln", txt.take(65), badgeColor = bCol)
            }
            showStyledMenuDialog(
                title = "نتائج البحث (${matches.size})",
                subtitle = query,
                items = opts
            ) { idx ->
                val (f, ln, _) = shown[idx]
                openFileInTab(f)
                jumpToLine(ln)
            }
        }
    }

    private fun searchRecursive(dir: File, query: String, out: MutableList<Triple<File, Int, String>>) {
        val children = dir.listFiles() ?: return
        for (c in children) {
            if (c.isDirectory) {
                if (c.name == ".git" || c.name == ".yweb_trash") continue
                searchRecursive(c, query, out)
            } else if (c.length() <= 250_000L) {
                val lines = try { c.readLines() } catch (_: Exception) { continue }
                lines.forEachIndexed { idx, line ->
                    if (line.contains(query, ignoreCase = true)) {
                        out.add(Triple(c, idx + 1, line.trim()))
                    }
                }
            }
        }
    }

    private fun showFindReplaceDialog() {
        showStyledInputDialog(
            title = "بحث واستبدال",
            subtitle = "Find & Replace",
            fields = listOf(
                DialogField("النص المطلوب البحث عنه", "Find...", isLtr = true),
                DialogField("النص البديل", "Replace with...", isLtr = true)
            ),
            checkLabel = "استبدال في كامل المشروع (وليس الملف الحالي فقط)",
            positiveText = "معاينة وتطبيق"
        ) { vals, allProject ->
            val target = vals[0]
            val rep = vals[1]
            if (target.isEmpty()) return@showStyledInputDialog

            if (!allProject) {
                val cur = codeEditor.text.toString()
                val count = cur.split(target).size - 1
                if (count <= 0) {
                    toast("لم يتم العثور على «$target»")
                    return@showStyledInputDialog
                }
                showStyledConfirmDialog(
                    title = "تأكيد الاستبدال",
                    message = "سيتم استبدال $count موضع في الملف الحالي.",
                    positiveText = "تطبيق",
                    onPositive = {
                        val updated = cur.replace(target, rep)
                        replaceEditorTextPreservingUndo(updated)
                        toast("تم استبدال $count موضع (قابل للتراجع بـ ↶)")
                    }
                )
            } else {
                saveAllDirtyTabs(silent = true)
                var filesChanged = 0
                var totalHits = 0
                val textFiles = projectRoot.walkTopDown().filter {
                    it.isFile && !it.absolutePath.contains(".yweb_trash") && !it.absolutePath.contains(".git") && it.length() <= 250_000L
                }.toList()
                for (f in textFiles) {
                    val content = try { f.readText() } catch (_: Exception) { continue }
                    val hits = content.split(target).size - 1
                    if (hits > 0) {
                        totalHits += hits
                        filesChanged++
                    }
                }
                if (totalHits == 0) {
                    toast("لا توجد مطابقات في المشروع")
                    return@showStyledInputDialog
                }
                showStyledConfirmDialog(
                    title = "تأكيد الاستبدال الشامل",
                    message = "سيتم استبدال $totalHits موضع في $filesChanged ملف.",
                    positiveText = "تطبيق",
                    onPositive = {
                        for (f in textFiles) {
                            val content = try { f.readText() } catch (_: Exception) { continue }
                            if (content.contains(target)) {
                                val updated = content.replace(target, rep)
                                f.writeText(updated)
                                tabs.firstOrNull { it.file.canonicalPath == f.canonicalPath }?.let {
                                    it.buffer = updated
                                    it.dirty = false
                                }
                            }
                        }
                        if (activeTabIndex in tabs.indices) selectTab(activeTabIndex)
                        toast("تم استبدال $totalHits موضع في $filesChanged ملف")
                    }
                )
            }
        }
    }

    private fun selectNextOccurrence() {
        val text = codeEditor.text.toString()
        if (text.isEmpty()) return

        val cursor = codeEditor.cursor
        val selected = if (cursor.isSelected) {
            val s = computeOffsetAt(text, cursor.leftLine, cursor.leftColumn)
            val e = computeOffsetAt(text, cursor.rightLine, cursor.rightColumn)
            if (e > s) text.substring(s, e) else ""
        } else {
            extractWordAtCursor(text, cursor.leftLine, cursor.leftColumn)
        }

        if (selected.isBlank()) {
            toast("ضع المؤشر على كلمة أو حدد نصاً أولاً")
            return
        }

        val afterPos = computeOffsetAt(text, cursor.rightLine, cursor.rightColumn)
        var foundIdx = text.indexOf(selected, startIndex = afterPos)
        if (foundIdx < 0) foundIdx = text.indexOf(selected, startIndex = 0)
        if (foundIdx < 0) {
            toast("لا يوجد تكرار آخر")
            return
        }

        val (sl, sc) = offsetToLineCol(text, foundIdx)
        val (el, ec) = offsetToLineCol(text, foundIdx + selected.length)
        codeEditor.setSelectionRegion(sl, sc, el, ec)
        toast("تم تحديد التكرار التالي عند سطر ${sl + 1}")
    }

    private fun showGoToLineDialog() {
        showStyledInputDialog(
            title = "الانتقال إلى سطر",
            subtitle = "Lines: 1 - ${codeEditor.text.lineCount}",
            fields = listOf(DialogField("رقم السطر", "1..${codeEditor.text.lineCount}", inputType = InputType.TYPE_CLASS_NUMBER, isLtr = true)),
            positiveText = "انتقال"
        ) { vals, _ ->
            val ln = vals[0].toIntOrNull() ?: return@showStyledInputDialog
            jumpToLine(ln)
        }
    }

    private fun jumpToLine(lineOneBased: Int) {
        val idx = (lineOneBased - 1).coerceIn(0, (codeEditor.text.lineCount - 1).coerceAtLeast(0))
        codeEditor.setSelection(idx, 0)
    }

    private fun showOutlineDialog() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val outline = ProjectSymbolIndex.extractOutline(codeEditor.text.toString(), tab.file.extension.lowercase())
        if (outline.isEmpty()) {
            toast("لم يتم العثور على دوال أو رموز في ${tab.file.name}")
            return
        }
        val opts = outline.map {
            val col = when (it.kind) {
                "fn" -> 0xFF563D7C.toInt()
                "class" -> 0xFF3178C6.toInt()
                "css" -> 0xFF007ACC.toInt()
                "table" -> 0xFF1F8A70.toInt()
                else -> 0xFF4F5D95.toInt()
            }
            DialogOption(it.kind.uppercase().take(3), "سطر ${it.line}", it.name, badgeColor = col)
        }
        showStyledMenuDialog(
            title = "هيكل الملف",
            subtitle = tab.file.name,
            items = opts
        ) { which -> jumpToLine(outline[which].line) }
    }

    private fun toggleBookmarkAtCursor() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val ln = codeEditor.cursor.leftLine + 1
        val path = tab.file.canonicalPath
        val existing = bookmarks.indexOfFirst { it.filePath == path && it.line == ln }
        if (existing >= 0) {
            bookmarks.removeAt(existing)
            toast("تمت إزالة العلامة المرجعية من سطر $ln")
        } else {
            val preview = codeEditor.text.getLineString(ln - 1).trim().take(42)
            bookmarks.add(BookmarkEntry(path, tab.file.name, ln, preview))
            toast("تمت إضافة علامة مرجعية في ${tab.file.name}:$ln")
        }
    }

    private fun showBookmarksDialog() {
        if (bookmarks.isEmpty()) {
            toast("لا توجد علامات مرجعية بعد — أضف علامة من قائمة ⋮")
            return
        }
        val opts = bookmarks.map {
            DialogOption("🔖", "${it.fileName} — سطر ${it.line}", it.preview)
        }
        showStyledMenuDialog(
            title = "العلامات المرجعية (${bookmarks.size})",
            subtitle = "Bookmarks",
            items = opts,
            footerText = "مسح الكل",
            footerDestructive = true,
            onFooter = {
                bookmarks.clear()
                toast("تم مسح جميع العلامات المرجعية")
            }
        ) { which ->
            val bm = bookmarks[which]
            val f = File(bm.filePath)
            if (f.exists()) {
                openFileInTab(f)
                jumpToLine(bm.line)
            }
        }
    }

    private fun showLinkLocalLibraryDialog() {
        val libs = symbolSnapshot.relativeFiles.filter {
            val e = it.substringAfterLast('.', "").lowercase()
            e == "css" || e == "js" || e == "php"
        }
        if (libs.isEmpty()) {
            toast("لا توجد ملفات CSS/JS/PHP محلية لربطها")
            return
        }
        val opts = libs.map { rel ->
            val (badge, bCol) = fileBadge(File(rel))
            val desc = when (badge) {
                "CSS" -> "<link rel=\"stylesheet\" href=\"$rel\">"
                "JS" -> "<script src=\"$rel\"></script>"
                else -> "require_once \"$rel\";"
            }
            DialogOption(badge, rel, desc, badgeColor = bCol)
        }
        showStyledMenuDialog(
            title = "ربط ملف أو مكتبة محلية",
            subtitle = "Insert local reference",
            items = opts
        ) { which ->
            val rel = libs[which]
            val snip = when (rel.substringAfterLast('.', "").lowercase()) {
                "css" -> "<link rel=\"stylesheet\" href=\"$rel\">\n"
                "js" -> "<script src=\"$rel\"></script>\n"
                else -> "require_once \"$rel\";\n"
            }
            codeEditor.insertText(snip, snip.length)
            toast("تم إدراج ربط $rel")
        }
    }

    private fun toggleCommentSelection() {
        val cur = codeEditor.text.toString()
        val startLn = codeEditor.cursor.leftLine
        val endLn = codeEditor.cursor.rightLine
        val updated = CodeFormatter.toggleComment(cur, startLn, endLn, resolveEffectiveMode())
        replaceEditorTextPreservingUndo(updated)
        val safeLn = startLn.coerceIn(0, (codeEditor.text.lineCount - 1).coerceAtLeast(0))
        codeEditor.setSelection(safeLn, 0)
    }

    private fun formatActiveDocument() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val cur = codeEditor.text.toString()
        val formatted = CodeFormatter.format(cur, tab.file.extension.lowercase(), tabSize)
        replaceEditorTextPreservingUndo(formatted)
        toast("تم تنسيق ${tab.file.name} (قابل للتراجع بـ ↶)")
    }

    private fun replaceEditorTextPreservingUndo(newText: String) {
        val content = codeEditor.text
        val cur = content.toString()
        if (cur == newText) return
        val endLine = (content.lineCount - 1).coerceAtLeast(0)
        val endCol = content.getLine(endLine).length
        isProgrammaticEdit = true
        content.beginBatchEdit()
        try {
            content.replace(0, 0, endLine, endCol, newText)
        } finally {
            content.endBatchEdit()
            isProgrammaticEdit = false
        }
        tabs.getOrNull(activeTabIndex)?.let {
            it.buffer = newText
            it.dirty = true
        }
        renderTabs()
        updateProjectChip()
        updateUndoRedoButtons()
    }

    private fun applyQuickFixToActiveTab() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val fixed = ProjectDiagnostics.applyQuickFix(codeEditor.text.toString(), tab.file.extension.lowercase(), tabSize)
        replaceEditorTextPreservingUndo(fixed)
        toast("تم تطبيق الإصلاح السريع (قابل للتراجع بـ ↶)")
    }

    // -------------------------------------------------------------------------
    // Diagnostics & Project Symbols Indexing
    // -------------------------------------------------------------------------
    private fun runDiagnosticsAndSymbols() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val text = codeEditor.text.toString()
        val file = tab.file
        val root = projectRoot

        ioExecutor.execute {
            val snap = ProjectSymbolIndex.scanProject(root, text, file.extension.lowercase())
            val diags = ProjectDiagnostics.analyze(text, file, root)
            symbolSnapshot = snap

            uiHandler.post {
                activeDiagnostics = diags
                val errs = diags.count { it.isError }
                val warns = diags.count { !it.isError }
                problemsBadgeBtn.text = "⊗$errs ⚠$warns"
                problemsBadgeBtn.setTextColor(if (errs > 0) colRed else if (warns > 0) colWarn else colTeal)

                val container = DiagnosticsContainer()
                val lines = text.split("\n")
                for (d in diags) {
                    val lnIdx = (d.line - 1).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
                    val startOffset = computeOffsetAt(text, lnIdx, 0)
                    val endOffset = (startOffset + lines.getOrElse(lnIdx) { "" }.length).coerceAtLeast(startOffset + 1).coerceAtMost(text.length)
                    if (startOffset < endOffset) {
                        val sev = if (d.isError) DiagnosticRegion.SEVERITY_ERROR else DiagnosticRegion.SEVERITY_WARNING
                        container.addDiagnostic(DiagnosticRegion(startOffset, endOffset, sev))
                    }
                }
                codeEditor.setDiagnostics(container)

                problemsListCol.removeAllViews()
                if (diags.isEmpty()) {
                    val okView = TextView(this).apply {
                        this.text = "✓ لا توجد أخطاء أو روابط مفقودة في ${file.name}"
                        setTextColor(colTeal)
                        textSize = 11.5f
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                    }
                    problemsListCol.addView(okView)
                } else {
                    for (d in diags) {
                        val row = TextView(this).apply {
                            this.text = "${if (d.isError) "⊗" else "⚠"} سطر ${d.line}: ${d.message}"
                            setTextColor(if (d.isError) colRed else colWarn)
                            textSize = 11.5f
                            setPadding(dp(8), dp(6), dp(8), dp(6))
                            background = borderedDrawable(colBg, colBorder, 5)
                            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                bottomMargin = dp(4)
                            }
                            setOnClickListener { jumpToLine(d.line) }
                        }
                        problemsListCol.addView(row)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Projects, Starter Templates, Server Settings & Clean Student ZIP Export
    // -------------------------------------------------------------------------
    private fun showProjectMenuDialog() {
        val excludedDirs = setOf("database", ".backups", ".yweb_backups", ".yweb_trash", ".git")
        val existingProjects = workspaceBaseDir.listFiles()
            ?.filter { it.isDirectory && it.name !in excludedDirs && !StarterTemplates.isUnmodifiedOldDemo(it) }
            ?.sortedWith(compareBy<File> { !it.name.equals("YwebGuide", ignoreCase = true) }.thenBy { it.name.lowercase() })
            .orEmpty()
        val dbCount = dbSyncManager.listDatabaseFiles(workspaceBaseDir).size
        val opts = mutableListOf(
            DialogOption("➕", "إنشاء مشروع جديد", "New Project"),
            DialogOption("🗄", "مجلد قواعد البيانات (database)", "$dbCount ملف • مزامنة مع Termux", badgeColor = 0xFF1F8A70.toInt()),
            DialogOption("📄", "إضافة قالب دراسي جاهز", "HTML5 / PDO / JSON API / SQL"),
            DialogOption("📥", "استيراد ملف أو مجلد عبر النظام", "Storage Access Framework"),
            DialogOption("📦", "تصدير حزمة طلابية نظيفة", "Export Clean ZIP")
        )
        existingProjects.forEach {
            val isGuide = it.name.equals("YwebGuide", ignoreCase = true)
            opts.add(
                DialogOption(
                    if (isGuide) "DOC" else "DIR",
                    if (isGuide) "📖 دليل التطبيق (YwebGuide)" else "فتح: ${it.name}",
                    it.absolutePath,
                    badgeColor = if (isGuide) 0xFF007ACC.toInt() else 0xFFB89500.toInt()
                )
            )
        }

        showStyledMenuDialog(
            title = "مشاريع Y-web",
            subtitle = if (usingSharedWorkspace) "Download/YwebWorkspace" else workspaceBaseDir.name,
            items = opts
        ) { which ->
            when (which) {
                0 -> showCreateProjectDialog()
                1 -> showDatabaseFolderDialog()
                2 -> showStarterTemplatesDialog()
                3 -> showSafImportDialog()
                4 -> exportStudentZipFlow()
                else -> switchProjectWithUnsavedCheck(existingProjects[which - 5])
            }
        }
    }

    private fun switchProjectWithUnsavedCheck(targetDir: File) {
        val doSwitch = {
            projectRoot = targetDir
            savePreferences()
            refreshProjectWorkspace()
            toast("تم فتح المشروع: ${targetDir.name}")
        }
        if (tabs.any { it.dirty }) {
            showStyledConfirmDialog(
                title = "تعديلات غير محفوظة",
                message = "توجد ملفات غير محفوظة في المشروع الحالي. هل تريد حفظها قبل التبديل؟",
                positiveText = "حفظ والتبديل",
                negativeText = "تبديل بدون حفظ",
                neutralText = "إلغاء",
                onPositive = {
                    saveAllDirtyTabs(silent = true)
                    doSwitch()
                },
                onNegative = { doSwitch() }
            )
        } else {
            doSwitch()
        }
    }

    private fun showCreateProjectDialog() {
        showStyledInputDialog(
            title = "مشروع جديد",
            subtitle = if (usingSharedWorkspace) "Download/YwebWorkspace" else workspaceBaseDir.name,
            fields = listOf(DialogField("اسم المشروع", "StudentApp", isLtr = true)),
            positiveText = "إنشاء"
        ) { vals, _ ->
            val name = vals[0].trim().replace(Regex("""[^\w\-]"""), "_")
            if (name.isEmpty()) return@showStyledInputDialog
            val dir = File(workspaceBaseDir, name)
            StarterTemplates.createNewProject(dir, name)
            switchProjectWithUnsavedCheck(dir)
        }
    }

    private fun showCreateFileDialog() {
        showStyledInputDialog(
            title = "إنشاء ملف جديد",
            subtitle = projectRoot.name,
            fields = listOf(DialogField("اسم الملف مع الامتداد", "login.php / styles.css", isLtr = true)),
            positiveText = "إنشاء"
        ) { vals, _ ->
            val name = vals[0].trim()
            if (name.isEmpty() || name.contains("..")) return@showStyledInputDialog
            val file = File(projectRoot, name)
            file.parentFile?.mkdirs()
            if (!file.exists()) file.writeText("")
            renderExplorer()
            openFileInTab(file)
            toast("تم إنشاء $name")
        }
    }

    private fun showCreateFolderDialog() {
        showStyledInputDialog(
            title = "إنشاء مجلد جديد",
            subtitle = projectRoot.name,
            fields = listOf(DialogField("اسم المجلد", "assets / includes", isLtr = true)),
            positiveText = "إنشاء"
        ) { vals, _ ->
            val name = vals[0].trim().replace("/", "")
            if (name.isEmpty()) return@showStyledInputDialog
            File(projectRoot, name).mkdirs()
            renderExplorer()
            toast("تم إنشاء مجلد $name")
        }
    }

    private fun showStarterTemplatesDialog() {
        val opts = listOf(
            DialogOption("HTML", "صفحة HTML5 نموذجية", "page.html", badgeColor = 0xFFE34C26.toInt()),
            DialogOption("PHP", "اتصال وعمليات PHP + MySQL PDO", "db_crud.php", badgeColor = 0xFF4F5D95.toInt()),
            DialogOption("JSON", "واجهة JSON API بـ PHP", "json_api.php + data.json", badgeColor = 0xFF007ACC.toInt()),
            DialogOption("SQL", "مخطط جدول SQL جاهز", "schema.sql", badgeColor = 0xFF1F8A70.toInt())
        )
        val keys = arrayOf("html5", "pdo_crud", "json_api", "sql")
        showStyledMenuDialog(
            title = "قوالب دراسية جاهزة",
            subtitle = "Starter Templates",
            items = opts
        ) { which ->
            val created = StarterTemplates.applyTemplate(projectRoot, keys[which])
            renderExplorer()
            openFileInTab(created)
            runDiagnosticsAndSymbols()
            toast("تم إنشاء ${created.name}")
        }
    }

    private fun exportStudentZipFlow() {
        saveAllDirtyTabs(silent = true)
        val flagged = ZipExportHelper.findSensitiveOrHiddenFiles(projectRoot)
        if (flagged.isNotEmpty()) {
            val preview = flagged.take(8).joinToString("\n• ", prefix = "• ")
            showStyledConfirmDialog(
                title = "تنبيه ملفات مخفية أو حساسة",
                message = "تم العثور على ملفات مخفية أو مؤقتة/حساسة:\n$preview\n\nيُنصح باستبعادها قبل تسليم الواجب الجامعي.",
                positiveText = "تصدير نظيف",
                negativeText = "تصدير الكل",
                neutralText = "إلغاء",
                onPositive = { runZipExport(excludeSensitive = true) },
                onNegative = { runZipExport(excludeSensitive = false) }
            )
        } else {
            runZipExport(excludeSensitive = true)
        }
    }

    private fun runZipExport(excludeSensitive: Boolean) {
        ioExecutor.execute {
            try {
                val outDir = if (hasStorageAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "YwebExports").apply { mkdirs() }
                } else {
                    File(getExternalFilesDir(null) ?: filesDir, "Exports").apply { mkdirs() }
                }
                val zipFile = File(outDir, "${projectRoot.name}_clean.zip")
                val count = ZipExportHelper.exportProjectZip(projectRoot, zipFile, excludeSensitive)
                uiHandler.post {
                    showStyledConfirmDialog(
                        title = "تم إنشاء حزمة ZIP نظيفة",
                        message = "تم ضغط $count ملف بنجاح في:\n${zipFile.absolutePath}",
                        positiveText = "مشاركة / فتح الحزمة",
                        negativeText = "إغلاق",
                        onPositive = { openFileExternally(zipFile) }
                    )
                }
            } catch (e: Exception) {
                uiHandler.post { toast("فشل التصدير: ${e.message}") }
            }
        }
    }

    private fun showServerSettingsDialog() {
        val (card, _, dialog) = createDialogShell("إعدادات خادم المشروع", "Local / Termux PHP / Custom")

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        fun makeInput(label: String, hint: String, value: String): EditText {
            body.addView(TextView(this).apply {
                text = label
                setTextColor(colTeal)
                textSize = 11.5f
                setPadding(0, dp(4), 0, dp(4))
            })
            return EditText(this).apply {
                this.hint = hint
                setText(value)
                setTextColor(Color.WHITE)
                setHintTextColor(0xFF6E7681.toInt())
                textSize = 12.5f
                typeface = Typeface.MONOSPACE
                isSingleLine = true
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                textDirection = View.TEXT_DIRECTION_LTR
                background = borderedDrawable(colBg, colBorder, 8)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }.also { body.addView(it) }
        }

        val tInput = makeInput("رابط Termux PHP", "http://127.0.0.1:8000", termuxUrl)
        val cInput = makeInput("رابط استضافة أو مخصص (اختياري)", "https://example.com", customUrl)

        val applyMode: (String) -> Unit = { mode ->
            serverMode = mode
            termuxUrl = tInput.text.toString().trim().ifEmpty { "http://127.0.0.1:8000" }
            customUrl = cInput.text.toString().trim()
            savePreferences()
            updateServerStatusLabel()
            dialog.dismiss()
            if (previewOverlay.visibility == View.VISIBLE) reloadPreviewCurrentTarget()
            if (settingsOverlay.visibility == View.VISIBLE) populateSettingsCards()
        }

        val modeOpts = listOf(
            Triple("local", "🌐 خادم محلي مدمج (HTML / CSS / JS)", "Port :${localServer.port}"),
            Triple("termux", "🐘 Termux PHP (:8000)", "Executes .php + MariaDB / SQLite"),
            Triple("custom", "🔗 رابط مخصص / استضافة", "Custom remote or LAN URL")
        )
        for ((modeKey, lbl, sub) in modeOpts) {
            val selected = serverMode == modeKey
            val optRow = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = borderedDrawable(if (selected) 0xFF04395E.toInt() else colBg, if (selected) colAccent else colBorder, 9)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
                setOnClickListener { applyMode(modeKey) }
            }
            optRow.addView(TextView(this).apply {
                text = if (selected) "✓ $lbl" else lbl
                setTextColor(Color.WHITE)
                textSize = 12.5f
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            })
            optRow.addView(TextView(this).apply {
                text = sub
                setTextColor(if (selected) colTeal else colMuted)
                textSize = 10f
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
            })
            body.addView(optRow)
        }

        card.addView(body)
        presentDialog(dialog)
    }

    private fun updateAiHeaderBadge() {
        if (!::aiModelBadge.isInitialized) return
        aiModelBadge.text = if (aiEndpoint.isNotBlank()) {
            "Custom API • ${aiModel.ifBlank { "model" }}"
        } else {
            "Gemini • ${geminiAssistant.getModel()}"
        }
    }

    private fun renderAiHistory() {
        if (!::aiOutputView.isInitialized) return
        val history = geminiAssistant.loadHistory()
        if (history.isEmpty()) {
            aiOutputView.text = "المساعد الافتراضي: Gemini (${geminiAssistant.getModel()}).\n" +
                "أدخل مفتاح Gemini API محلياً من «إعداد المفتاح»، ثم اكتب سؤالك البرمجي.\n" +
                "يمكنك أيضاً الاستمرار بالعمل المحلي الكامل بدون إنترنت."
            return
        }
        val formatted = buildString {
            history.forEachIndexed { idx, msg ->
                val who = if (msg.role == "user") "أنت:" else "Gemini:"
                append("$who\n${msg.text}")
                if (idx != history.lastIndex) append("\n\n────────────\n\n")
            }
        }
        aiOutputView.text = formatted
        if (::aiOutputScroll.isInitialized) {
            aiOutputScroll.post { aiOutputScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun showAiConfigDialog() {
        val (card, _, dialog) = createDialogShell("إعداد Gemini AI", "الافتراضي: ${GeminiAssistant.DEFAULT_MODEL} • يُحفظ محلياً")

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        fun makeField(lbl: String, hint: String, value: String, secret: Boolean = false): EditText {
            body.addView(TextView(this).apply {
                text = lbl
                setTextColor(colTeal)
                textSize = 11.5f
                setPadding(0, dp(3), 0, dp(3))
            })
            return EditText(this).apply {
                this.hint = hint
                setText(value)
                setTextColor(Color.WHITE)
                setHintTextColor(0xFF6E7681.toInt())
                textSize = 12f
                typeface = Typeface.MONOSPACE
                isSingleLine = true
                inputType = if (secret) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                }
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                textDirection = View.TEXT_DIRECTION_LTR
                background = borderedDrawable(colBg, colBorder, 8)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }.also { body.addView(it) }
        }

        val currentKey = geminiAssistant.getApiKey().ifBlank { aiApiKey }
        val currentModel = if (aiEndpoint.isNotBlank() && aiModel.isNotBlank()) aiModel else geminiAssistant.getModel()
        val keyInput = makeField("مفتاح Gemini API (محلي فقط)", "AIza...", currentKey, secret = true)
        val modelInput = makeField("اسم النموذج (Model Name)", GeminiAssistant.DEFAULT_MODEL, currentModel)
        val epInput = makeField("Endpoint مخصص (اختياري — اتركه فارغاً لـ Gemini)", "https://api.openai.com/v1/chat/completions", aiEndpoint)

        body.addView(TextView(this).apply {
            text = "ملاحظة: اترك حقل Endpoint فارغاً للاتصال المباشر بـ Google Gemini (${GeminiAssistant.DEFAULT_MODEL})."
            setTextColor(colMuted)
            textSize = 10.5f
            textDirection = View.TEXT_DIRECTION_RTL
        })

        card.addView(body)
        card.addView(View(this).apply {
            setBackgroundColor(colBorder)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        })

        val btnBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val clearBtn = dialogActionButton("مسح المفتاح", colDangerBg, null) {
            geminiAssistant.saveApiKey("")
            aiApiKey = ""
            savePreferences()
            updateAiHeaderBadge()
            dialog.dismiss()
            if (settingsOverlay.visibility == View.VISIBLE) populateSettingsCards()
            toast("تم مسح المفتاح")
        }
        (clearBtn.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        val saveBtn = dialogActionButton("حفظ محلياً", colAccent, null) {
            val savedKey = keyInput.text.toString().trim()
            val savedEp = epInput.text.toString().trim()
            val savedModel = modelInput.text.toString().trim().ifBlank { GeminiAssistant.DEFAULT_MODEL }
            aiEndpoint = savedEp
            aiModel = savedModel
            aiApiKey = savedKey
            geminiAssistant.saveApiKey(savedKey)
            geminiAssistant.saveModel(savedModel)
            savePreferences()
            updateAiHeaderBadge()
            dialog.dismiss()
            if (settingsOverlay.visibility == View.VISIBLE) populateSettingsCards()
            toast("تم حفظ إعدادات ${if (savedEp.isBlank()) "Gemini" else "API"}")
        }
        btnBar.addView(clearBtn)
        btnBar.addView(saveBtn)
        card.addView(btnBar)
        presentDialog(dialog)
    }

    private fun sendOptionalApiPrompt() {
        val prompt = aiPromptInput.text.toString().trim()
        if (prompt.isEmpty()) return

        val includeCode = ::aiIncludeCodeCheck.isInitialized && aiIncludeCodeCheck.isChecked
        val activeTab = tabs.getOrNull(activeTabIndex)
        val codeContext = if (includeCode && activeTab != null) codeEditor.text.toString() else null
        val fileName = if (includeCode) activeTab?.file?.name else null

        aiPromptInput.setText("")
        aiSendBtn.isEnabled = false
        val useCustomEndpoint = aiEndpoint.isNotBlank()
        aiOutputView.text = if (useCustomEndpoint) "جاري الاتصال بواجهة API المخصصة..." else "جاري الاتصال بـ Gemini (${geminiAssistant.getModel()})..."

        ioExecutor.execute {
            val reply = if (useCustomEndpoint) {
                if (aiApiKey.isBlank() || aiModel.isBlank()) {
                    "أدخل مفتاح API واسم النموذج أولاً من «إعداد المفتاح»."
                } else {
                    try {
                        val content = buildString {
                            if (!fileName.isNullOrBlank()) append("الملف: $fileName\n")
                            if (!codeContext.isNullOrBlank()) append("الكود:\n```\n${codeContext.take(6000)}\n```\n")
                            append(prompt)
                        }
                        val conn = (URL(aiEndpoint).openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 25000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json")
                            setRequestProperty("Authorization", "Bearer $aiApiKey")
                        }
                        val payload = JSONObject().apply {
                            put("model", aiModel)
                            put("messages", JSONArray().apply {
                                put(JSONObject().put("role", "user").put("content", content))
                            })
                        }
                        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
                        try {
                            JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                        } catch (_: Exception) {
                            raw.ifBlank { "HTTP ${conn.responseCode}" }
                        }
                    } catch (e: Exception) {
                        "تعذّر الاتصال بـ API: ${e.message}"
                    }
                }
            } else {
                val res = geminiAssistant.askGemini(prompt, codeContext, fileName)
                res.getOrElse { it.message ?: "حدث خطأ غير معروف أثناء الاتصال بـ Gemini." }
            }

            val history = geminiAssistant.loadHistory()
            history.add(AiMessage("user", prompt))
            history.add(AiMessage("assistant", reply))
            geminiAssistant.saveHistory(history)

            uiHandler.post {
                renderAiHistory()
                aiSendBtn.isEnabled = true
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private fun applyEditorSettings() {
        codeEditor.setTextSize(editorFontSize)
        codeEditor.isWordwrap = wordWrap
        codeEditor.tabWidth = tabSize
        webLanguage.autoClosePairs = autoClosePairs
        codeEditor.nonPrintablePaintingFlags = if (showWhitespace) {
            CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or
                CodeEditor.FLAG_DRAW_WHITESPACE_INNER or
                CodeEditor.FLAG_DRAW_WHITESPACE_TRAILING
        } else {
            0
        }
    }

    private fun toggleSidebarVisibility() {
        sidebarVisible = !sidebarVisible
        activityBar.visibility = if (sidebarVisible) View.VISIBLE else View.GONE
        if (!sidebarVisible) setExplorerVisible(false)
    }

    private fun setExplorerVisible(show: Boolean) {
        if (show) {
            sidebarVisible = true
            activityBar.visibility = View.VISIBLE
            renderExplorer()
        }
        explorerPanel.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun replaceEditorTextKeepingDirty(newText: String) {
        isProgrammaticEdit = true
        codeEditor.setText(newText)
        isProgrammaticEdit = false
        tabs.getOrNull(activeTabIndex)?.buffer = newText
        updateUndoRedoButtons()
    }

    private fun showUnsavedExitDialog() {
        val dirtyNames = tabs.filter { it.dirty }.joinToString("، ") { it.file.name }
        showStyledConfirmDialog(
            title = "ملفات غير محفوظة",
            message = "توجد تعديلات غير محفوظة في:\n$dirtyNames",
            positiveText = "حفظ والخروج",
            negativeText = "خروج بدون حفظ",
            neutralText = "إلغاء",
            onPositive = {
                saveAllDirtyTabs(silent = true)
                finish()
            },
            onNegative = { finish() }
        )
    }

    private fun computeCursorOffset(fullText: String): Int {
        return computeOffsetAt(fullText, codeEditor.cursor.leftLine, codeEditor.cursor.leftColumn)
    }

    private fun computeOffsetAt(fullText: String, targetLine: Int, targetCol: Int): Int {
        val lines = fullText.split("\n")
        var offset = 0
        val clampedLine = targetLine.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        for (i in 0 until clampedLine) {
            offset += lines[i].length + 1
        }
        val col = targetCol.coerceIn(0, lines.getOrElse(clampedLine) { "" }.length)
        return (offset + col).coerceIn(0, fullText.length)
    }

    private fun offsetToLineCol(fullText: String, offset: Int): Pair<Int, Int> {
        val clamped = offset.coerceIn(0, fullText.length)
        var ln = 0
        var lastNl = -1
        for (i in 0 until clamped) {
            if (fullText[i] == '\n') {
                ln++
                lastNl = i
            }
        }
        return ln to (clamped - lastNl - 1)
    }

    private fun extractWordAtCursor(fullText: String, line: Int, col: Int): String {
        val lines = fullText.split("\n")
        val row = lines.getOrElse(line) { return "" }
        if (row.isEmpty()) return ""
        val c = col.coerceIn(0, row.length - 1)
        fun isIdent(ch: Char) = ch.isLetterOrDigit() || ch == '_' || ch == '$' || ch == '-'
        if (!isIdent(row[c])) return ""
        var s = c
        var e = c + 1
        while (s > 0 && isIdent(row[s - 1])) s--
        while (e < row.length && isIdent(row[e])) e++
        return row.substring(s, e)
    }

    private fun createSettingsCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = borderedDrawable(colSidebar, colBorder, 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }
        val hdr = TextView(this).apply {
            text = title
            setTextColor(colTeal)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        card.addView(hdr)
        return card
    }

    private fun settingsRowButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(colText)
            textSize = 12.5f
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = borderedDrawable(colBg, colBorder, 7)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun iconHeaderBtn(icon: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = icon
            contentDescription = desc
            textSize = 14f
            setTextColor(colText)
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = borderedDrawable(colTabInactive, colBorder, 6)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun compactToolbarBtn(label: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            contentDescription = desc
            textSize = 11f
            setTextColor(colText)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = borderedDrawable(colTabInactive, colBorder, 5)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(3)
            }
            setOnClickListener { onClick() }
        }
    }

    // -------------------------------------------------------------------------
    // GitHub Sync (Hybrid Termux Git / GitHub API)
    // -------------------------------------------------------------------------
    private fun showGitHubSyncDialog() {
        val info = gitSyncManager.inspectFolder(projectRoot)
        val activeBinding = info.savedBinding ?: info.localOriginSlug?.let {
            FolderRepoBinding(projectRoot.absolutePath, it, "main", SyncEngineMode.AUTO)
        } ?: if (projectRoot.name.startsWith("Y-web", ignoreCase = true)) {
            FolderRepoBinding(projectRoot.absolutePath, "ebrahimnooh29-cpu/Y-web-android", "main", SyncEngineMode.AUTO)
        } else {
            null
        }
        val subtitle = buildString {
            append("${projectRoot.name} • ")
            append(if (info.hasDotGit) ".git ✓" else "بدون .git")
            append(" • ")
            append(if (info.termuxInstalled) "Termux جاهز" else "API فقط")
            if (activeBinding != null) append("\n${activeBinding.repoSlug} (${activeBinding.branch}) [${activeBinding.mode.name}]")
            if (info.originMismatch) append("\n⚠ تنبيه: origin المحلي (${info.localOriginSlug}) يختلف عن الربط المحفوظ!")
        }

        val activeTabFile = tabs.getOrNull(activeTabIndex)?.file
        val opts = listOf(
            DialogOption("LINK", "ربط / تعديل مستودع GitHub", activeBinding?.repoSlug ?: "username/repo • Branch • Engine", badgeColor = 0xFF007ACC.toInt()),
            DialogOption("PULL", "سحب آمن من GitHub (Pull)", "pull --rebase مع نسخة احتياطية", badgeColor = 0xFF1F8A70.toInt()),
            DialogOption("PUSH", "رفع المشروع بالكامل (Push)", "حفظ + استبعاد الأسرار + push آمن", badgeColor = 0xFF2B6CB0.toInt()),
            DialogOption("FILE", "رفع الملف النشط فقط", activeTabFile?.name ?: "لا يوجد ملف مفتوح", badgeColor = 0xFF4F5D95.toInt()),
            DialogOption("TEST", "التحقق من الاتصال بالمستودع", "فحص المستودع عبر GitHub API", badgeColor = 0xFF555555.toInt()),
            DialogOption("PAT", "إعداد GitHub Token محلياً (PAT)", if (gitSyncManager.getToken().isNotBlank()) "محفوظ محلياً ✓" else "غير مضاف (مطلوب للرفع عبر API)", badgeColor = 0xFF8A6D1F.toInt()),
            DialogOption("INFO", "ملخص الملفات الجاهزة للمزامنة", "Quick Diff Summary", badgeColor = 0xFF444444.toInt()),
            DialogOption("ZIP", "تصدير حزمة ZIP نظيفة", "بديل محلي لمشاركة الواجب", badgeColor = 0xFFB89500.toInt())
        )

        showStyledMenuDialog(
            title = "GitHub Sync",
            subtitle = subtitle,
            items = opts
        ) { which ->
            when (which) {
                0 -> showGitHubBindingDialog(info, activeBinding)
                1 -> {
                    if (activeBinding == null || activeBinding.repoSlug.isBlank()) {
                        toast("اربط المشروع بمستودع GitHub أولاً")
                        showGitHubBindingDialog(info, null)
                    } else {
                        runGitSyncSafePull(activeBinding)
                    }
                }
                2 -> {
                    if (activeBinding == null || activeBinding.repoSlug.isBlank()) {
                        toast("اربط المشروع بمستودع GitHub أولاً")
                        showGitHubBindingDialog(info, null)
                    } else {
                        promptAndRunGitPush(activeBinding, singleFile = null)
                    }
                }
                3 -> {
                    if (activeTabFile == null) {
                        toast("افتح ملفاً أولاً لرفعه منفرداً")
                    } else if (activeBinding == null || activeBinding.repoSlug.isBlank()) {
                        toast("اربط المشروع بمستودع GitHub أولاً")
                        showGitHubBindingDialog(info, null)
                    } else {
                        promptAndRunGitPush(activeBinding, singleFile = activeTabFile)
                    }
                }
                4 -> {
                    if (activeBinding == null || activeBinding.repoSlug.isBlank()) {
                        toast("اربط المشروع بمستودع GitHub أولاً")
                    } else {
                        toast("جاري فحص المستودع...")
                        ioExecutor.execute {
                            val res = gitSyncManager.verifyRemoteRepoApi(activeBinding)
                            uiHandler.post {
                                showStyledConfirmDialog(
                                    title = if (res.success) "الاتصال ناجح" else "فشل التحقق",
                                    message = "${res.engineUsed}\n${res.message}",
                                    positiveText = "حسناً",
                                    negativeText = null,
                                    onPositive = {}
                                )
                            }
                        }
                    }
                }
                5 -> showGitHubTokenDialog()
                6 -> {
                    val summary = gitSyncManager.buildQuickDiffSummary(projectRoot)
                    showStyledConfirmDialog(
                        title = "ملخص ملفات ${projectRoot.name}",
                        message = summary,
                        positiveText = "إغلاق",
                        negativeText = null,
                        onPositive = {}
                    )
                }
                7 -> exportStudentZipFlow()
            }
        }
    }

    private fun showGitHubBindingDialog(info: RepoInspectResult, existing: FolderRepoBinding?) {
        val currentSlug = existing?.repoSlug ?: info.localOriginSlug ?: if (projectRoot.name.startsWith("Y-web", ignoreCase = true)) "ebrahimnooh29-cpu/Y-web-android" else ""
        val currentBranch = existing?.branch ?: "main"
        val currentMode = existing?.mode?.name ?: "AUTO"
        showStyledInputDialog(
            title = "ربط مجلد بمستودع GitHub",
            subtitle = projectRoot.name,
            fields = listOf(
                DialogField("رابط المستودع أو owner/repo", "ebrahimnooh29-cpu/Y-web-android", currentSlug, isLtr = true),
                DialogField("الفرع (Branch)", "main", currentBranch, isLtr = true),
                DialogField("المحرك (AUTO / TERMUX / API)", "AUTO", currentMode, isLtr = true)
            ),
            positiveText = "حفظ الربط"
        ) { vals, _ ->
            val parsed = gitSyncManager.parseGitHubUrl(vals[0])
            if (parsed == null) {
                toast("صيغة الرابط أو owner/repo غير صالحة")
                return@showStyledInputDialog
            }
            val branch = vals[1].trim().ifBlank { parsed.branch ?: "main" }
            val modeStr = vals[2].trim().uppercase()
            val mode = SyncEngineMode.values().firstOrNull { it.name == modeStr } ?: SyncEngineMode.AUTO
            val binding = FolderRepoBinding(projectRoot.absolutePath, parsed.slug, branch, mode)
            gitSyncManager.saveBinding(binding)
            toast("تم ربط ${projectRoot.name} بـ ${parsed.slug} ($branch)")
        }
    }

    private fun showGitHubTokenDialog() {
        showStyledInputDialog(
            title = "GitHub Personal Access Token",
            subtitle = "يُحفظ محلياً فقط ولا يُرفع إلى المستودع",
            fields = listOf(
                DialogField(
                    "التوكن (PAT — اتركه فارغاً للمسح)",
                    "ghp_... أو github_pat_...",
                    gitSyncManager.getToken(),
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    isLtr = true
                )
            ),
            positiveText = "حفظ محلياً"
        ) { vals, _ ->
            val t = vals[0].trim()
            gitSyncManager.saveToken(t)
            toast(if (t.isEmpty()) "تم مسح التوكن" else "تم حفظ GitHub Token محلياً")
        }
    }

    private fun runGitSyncSafePull(binding: FolderRepoBinding) {
        saveAllDirtyTabs(silent = true)
        toast("جاري السحب الآمن من ${binding.repoSlug}...")
        ioExecutor.execute {
            val outcome = gitSyncManager.safePull(projectRoot, binding)
            uiHandler.post {
                if (outcome.success && outcome.engineUsed.contains("API")) {
                    tabs.forEachIndexed { idx, tab ->
                        if (!tab.dirty && tab.file.exists()) {
                            val diskTxt = try { tab.file.readText() } catch (_: Exception) { null }
                            if (diskTxt != null && diskTxt != tab.buffer) {
                                tab.buffer = diskTxt
                                if (idx == activeTabIndex) replaceEditorTextKeepingDirty(diskTxt)
                            }
                        }
                    }
                    renderTabs()
                    renderExplorer()
                    runDiagnosticsAndSymbols()
                }
                showStyledConfirmDialog(
                    title = if (outcome.success) "نتيجة السحب (${outcome.engineUsed})" else "فشل السحب",
                    message = outcome.message + (if (outcome.backupDir != null) "\n\nنسخة احتياطية:\n${outcome.backupDir.name}" else ""),
                    positiveText = "حسناً",
                    negativeText = null,
                    onPositive = {}
                )
            }
        }
    }

    private fun promptAndRunGitPush(binding: FolderRepoBinding, singleFile: File?) {
        val defaultMsg = if (singleFile != null) "update ${singleFile.name} from Y-web" else "sync ${projectRoot.name} from Y-web"
        showStyledInputDialog(
            title = if (singleFile != null) "رفع ملف: ${singleFile.name}" else "رفع مشروع: ${projectRoot.name}",
            subtitle = "${binding.repoSlug} (${binding.branch})",
            fields = listOf(DialogField("رسالة الحفظ (Commit Message)", defaultMsg, defaultMsg, isLtr = true)),
            positiveText = "رفع آمن"
        ) { vals, _ ->
            saveAllDirtyTabs(silent = true)
            val msg = vals[0].trim().ifBlank { defaultMsg }
            toast("جاري الرفع الآمن...")
            ioExecutor.execute {
                val outcome = gitSyncManager.safePush(projectRoot, binding, msg, singleFile = singleFile)
                uiHandler.post {
                    showStyledConfirmDialog(
                        title = if (outcome.success) "نتيجة الرفع (${outcome.engineUsed})" else "فشل الرفع",
                        message = outcome.message,
                        positiveText = "حسناً",
                        negativeText = null,
                        onPositive = {}
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Explorer Folding & Pinning Helpers
    // -------------------------------------------------------------------------
    private fun collectAllSubfolderPaths(dir: File, depth: Int, out: MutableList<String>) {
        if (depth >= 5) return
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name != ".yweb_trash" && f.name != ".git" && f.name != ".yweb_backups") {
                out.add(f.canonicalPath)
                collectAllSubfolderPaths(f, depth + 1, out)
            }
        }
    }

    private fun toggleCollapseAllFolders() {
        val allDirs = mutableListOf<String>()
        collectAllSubfolderPaths(projectRoot, 0, allDirs)
        if (allDirs.isEmpty()) {
            toast("لا توجد مجلدات فرعية")
            return
        }
        val anyExpanded = allDirs.any { !collapsedFolderPaths.contains(it) }
        if (anyExpanded) {
            collapsedFolderPaths.addAll(allDirs)
            toast("تم طي جميع المجلدات")
        } else {
            collapsedFolderPaths.removeAll(allDirs.toSet())
            toast("تم توسيع جميع المجلدات")
        }
        savePreferences()
        renderExplorer()
    }

    private fun updateCollapseAllButton() {
        if (!::explorerCollapseAllBtn.isInitialized) return
        val allDirs = mutableListOf<String>()
        collectAllSubfolderPaths(projectRoot, 0, allDirs)
        val hasCollapsed = allDirs.any { collapsedFolderPaths.contains(it) }
        explorerCollapseAllBtn.setTextColor(if (hasCollapsed) colTeal else colText)
    }

    private fun updateExplorerPinButton() {
        if (!::explorerPinBtn.isInitialized) return
        val pinned = !autoHideExplorer
        explorerPinBtn.background = if (pinned) {
            borderedDrawable(0xFF04395E.toInt(), colAccent, 5)
        } else {
            borderedDrawable(colTabInactive, colBorder, 5)
        }
        explorerPinBtn.alpha = if (pinned) 1f else 0.72f
    }

    private fun expHeaderBtn(label: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            contentDescription = desc
            textSize = 10.5f
            setTextColor(colText)
            setPadding(dp(5), dp(4), dp(5), dp(4))
            background = borderedDrawable(colTabInactive, colBorder, 5)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(2)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun activityDrawableBtn(resId: Int, desc: String, onClick: () -> Unit): ImageView {
        return ImageView(this).apply {
            setImageResource(resId)
            contentDescription = desc
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                bottomMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    // -------------------------------------------------------------------------
    // v4.2 Completed Notes: Open With, Desktop Preview, Termux, Undo History
    // -------------------------------------------------------------------------
    private fun buildExternalFileBanner(): LinearLayout {
        externalFileBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF664D03.toInt())
            setPadding(dp(10), dp(5), dp(10), dp(5))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        externalFileBannerText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val copyBtn = miniActionBtn("نسخ إلى YwebWorkspace") {
            copyExternalFileToWorkspace()
        }
        externalFileBanner.addView(externalFileBannerText)
        externalFileBanner.addView(copyBtn)
        return externalFileBanner
    }

    private fun handleIncomingOpenWithIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_EDIT) return
        val uri = intent.data ?: return

        var displayName = "opened_file.txt"
        if (uri.scheme == "content") {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                }
            }
        } else if (uri.scheme == "file" && uri.path != null) {
            val direct = File(uri.path!!)
            if (direct.exists() && direct.canRead()) {
                if (isBinaryOrPdfFile(direct)) {
                    toast("ملف غير نصي: ${direct.name}")
                    return
                }
                openFileInTab(direct)
                updateExternalBannerForActiveTab()
                return
            }
        }

        val cleanName = displayName.replace(Regex("[^\\w\\-.\u0600-\u06FF]"), "_")
        val tmpFile = File(cacheDir, "external_$cleanName")
        if (isBinaryOrPdfFile(tmpFile)) {
            toast("ملف غير نصي: $displayName")
            return
        }
        try {
            contentResolver.openInputStream(uri)?.use { inp ->
                tmpFile.outputStream().use { out -> inp.copyTo(out) }
            }
            externalUriByTempPath[tmpFile.canonicalPath] = uri
            openFileInTab(tmpFile)
            updateExternalBannerForActiveTab()
        } catch (e: Exception) {
            toast("تعذر فتح الملف الخارجي: ${e.message}")
        }
    }

    private fun copyExternalFileToWorkspace() {
        val tab = tabs.getOrNull(activeTabIndex) ?: return
        val oldFile = tab.file
        val oldCanon = oldFile.canonicalPath
        val cleanName = oldFile.name.removePrefix("external_")
        val dest = File(projectRoot, cleanName)
        val content = codeEditor.text.toString()
        dest.writeText(content)
        externalUriByTempPath.remove(oldCanon)?.let { uri ->
            try {
                contentResolver.openOutputStream(uri, "wt")?.use {
                    it.write(content.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
            }
        }
        if (oldFile.parentFile?.canonicalPath == cacheDir.canonicalPath) {
            try { oldFile.delete() } catch (_: Exception) {}
        }
        tab.file = dest
        tab.buffer = content
        tab.dirty = false
        updateExternalBannerForActiveTab()
        renderTabs()
        renderExplorer()
        runDiagnosticsAndSymbols()
        toast("تم نسخ الملف إلى ${projectRoot.name}/$cleanName")
    }

    private fun applyPreviewViewportMode(log: Boolean = false) {
        if (!::previewWebView.isInitialized) return
        val parent = previewWebView.parent as? View ?: return
        val parentW = parent.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val parentH = parent.height.takeIf { it > 0 } ?: (resources.displayMetrics.heightPixels - dp(160))
        val density = resources.displayMetrics.density

        if (isDesktopPreviewMode) {
            // Desktop mode (fixed v4.2.3): v4.2.2 only called
            // setInitialScale(), which does NOT change the layout width when
            // the page has <meta name="viewport" content="width=device-width">.
            // The page kept laying out at phone width (fields stacked
            // vertically, huge text) while the badge falsely showed "28%".
            // Real desktop mode needs BOTH:
            //  1) the page itself laid out at 1280 CSS px (done by
            //     enforceDesktopViewport() rewriting the viewport meta), and
            //  2) that 1280px layout fitted into the screen width.
            // For (2) we use the classic approach: temporarily inflate the
            // WebView to the physical width of 1280 CSS px, load the page,
            // then shrink the VIEW with scaleX/scaleY while pinning it to
            // the top-start corner and clipping in the parent — the page
            // fills the screen edge-to-edge (no corner shrink, no black
            // border) and touch/pinch still work on the scaled view.
            val desktopCssWidth = 1280f
            val targetWidthPx = (desktopCssWidth * density).toInt().coerceAtLeast(parentW)
            val fitScale = (parentW.toFloat() / targetWidthPx.toFloat()).coerceIn(0.2f, 1.0f)
            desktopFitScale = fitScale
            desktopViewportApplied = false
            desktopViewportVerifyAttempts = 0
            val lp = (previewWebView.layoutParams as? FrameLayout.LayoutParams)
                ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            // Inflate to the physical 1280px width so the page really lays
            // out at 1280 CSS px, then scale the view down to fit the screen.
            lp.width = targetWidthPx
            lp.height = ((parentH.toFloat() / fitScale).toInt()).coerceAtLeast(parentH)
            lp.gravity = Gravity.TOP or Gravity.START
            previewWebView.layoutParams = lp
            previewWebView.scaleX = fitScale
            previewWebView.scaleY = fitScale
            previewWebView.pivotX = 0f
            previewWebView.pivotY = 0f
            previewWebView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            try {
                previewWebView.setInitialScale(100)
            } catch (_: Exception) { }
            previewWebView.requestLayout()

            if (log) {
                val pct = (fitScale * 100f).toInt()
                appendConsole("INFO", "وضع الحاسوب: ضبط العرض على 1280px وتصغيره لملاءمة الشاشة ($pct%)")
            }
            enforceDesktopViewport()
        } else {
            val lp = (previewWebView.layoutParams as? FrameLayout.LayoutParams)
                ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.NO_GRAVITY
            previewWebView.layoutParams = lp
            previewWebView.setLayerType(View.LAYER_TYPE_NONE, null)
            previewWebView.scaleX = 1f
            previewWebView.scaleY = 1f
            previewWebView.pivotX = 0f
            previewWebView.pivotY = 0f
            try { previewWebView.setInitialScale(0) } catch (_: Exception) { }
            previewWebView.requestLayout()
            if (log) {
                appendConsole("INFO", "وضع الهاتف مفعّل")
            }
            // Restore the original viewport meta if desktop mode changed it.
            try {
                previewWebView.evaluateJavascript(
                    "(function(){var m=document.querySelector('meta[name=viewport]');if(m){m.setAttribute('content','width=device-width, initial-scale=1');}window.dispatchEvent(new Event('resize'));return 'ok';})()",
                    null
                )
            } catch (_: Exception) { }
        }
    }

    // Forces the loaded page to lay out at 1280 CSS px by rewriting/creating
    // the viewport meta tag, then verifies window.innerWidth. If the page
    // ignores the meta (rare), the inflated+scaled WebView still gives a
    // 1280px layout viewport because useWideViewPort is on and the view is
    // physically 1280 CSS px wide. The verification result is logged so the
    // user can confirm from the console that desktop mode really engaged.
    private fun enforceDesktopViewport() {
        if (!::previewWebView.isInitialized || !isDesktopPreviewMode) return
        try {
            previewWebView.evaluateJavascript(
                """
                (function(){
                  var m = document.querySelector('meta[name="viewport"]');
                  if(!m){
                    m = document.createElement('meta');
                    m.setAttribute('name','viewport');
                    (document.head || document.documentElement).appendChild(m);
                  }
                  m.setAttribute('content','width=1280');
                  window.dispatchEvent(new Event('resize'));
                  return 'innerWidth=' + window.innerWidth;
                })()
                """.trimIndent(),
                null
            )
        } catch (_: Exception) { }
        // Verify after the browser has had a chance to relayout.
        desktopViewportVerifyAttempts = 0
        uiHandler.postDelayed({ verifyDesktopViewport() }, 450)
    }

    private fun verifyDesktopViewport() {
        if (!::previewWebView.isInitialized || !isDesktopPreviewMode) return
        try {
            previewWebView.evaluateJavascript(
                "(function(){return window.innerWidth + '|' + (window.visualViewport ? window.visualViewport.scale : 0);})()",
                { result ->
                    val raw = result?.trim('"') ?: ""
                    val parts = raw.split("|")
                    val innerW = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    val ok = innerW >= 1100
                    if (ok && !desktopViewportApplied) {
                        desktopViewportApplied = true
                        appendConsole("INFO", "وضع الحاسوب يعمل فعلياً: عرض الصفحة الآن ${innerW}px (المطلوب 1280px)")
                    } else if (!ok && desktopViewportVerifyAttempts < 2) {
                        desktopViewportVerifyAttempts++
                        enforceDesktopViewport()
                    } else if (!ok && !desktopViewportApplied) {
                        appendConsole(
                            "INFO",
                            "وضع الحاسوب: عرض الصفحة الحالي ${innerW}px — يتم التصغير البصري فقط، جرّب زر التحديث"
                        )
                        desktopViewportApplied = true
                    }
                }
            )
        } catch (_: Exception) { }
    }

    private fun toggleDesktopPreviewMode(btn: TextView) {
        isDesktopPreviewMode = !isDesktopPreviewMode
        val s = previewWebView.settings
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.textZoom = 100
        previewBaseScale = 0f
        previewCurrentScale = 0f
        previewZoomFactor = 1f
        if (::previewZoomBadge.isInitialized) {
            // Show the real fit percentage in desktop mode (e.g. "28%").
            previewZoomBadge.text = if (isDesktopPreviewMode) {
                val pw = (previewWebView.parent as? View)?.width?.takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                val tw = (1280f * resources.displayMetrics.density).toInt().coerceAtLeast(pw)
                desktopFitScale = (pw.toFloat() / tw.toFloat()).coerceIn(0.2f, 1.0f)
                "${(desktopFitScale * 100f).toInt().coerceIn(20, 100)}%"
            } else "100%"
        }

        if (isDesktopPreviewMode) {
            s.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            btn.text = "🖥"
            btn.background = pillDrawable(colAccent, 6)
            toast("تم تفعيل وضع الحاسوب (1280px)")
        } else {
            s.userAgentString = WebSettings.getDefaultUserAgent(this)
            btn.text = "📱"
            btn.background = borderedDrawable(colTabInactive, colBorder, 6)
            toast("تم العودة إلى وضع الهاتف")
        }

        applyPreviewViewportMode(log = true)
        // Changing the UA only affects the NEXT load, so reload the current
        // page — otherwise the old mobile rendering (or a black frame left
        // by the layout change) stays visible until a manual refresh.
        val currentUrl = previewWebView.url
        if (!currentUrl.isNullOrBlank() && currentUrl != "about:blank") {
            previewWebView.loadUrl(currentUrl)
        } else if (previewOverlay.visibility == View.VISIBLE) {
            reloadPreviewCurrentTarget()
        }
    }

    private fun showTermuxRunCommandDialog() {
        val projPath = projectRoot.absolutePath
        val (_, host, port) = parseTermuxEndpoint()
        val dbDir = dbSyncManager.ensureDatabaseDir(workspaceBaseDir)
        val dbCount = dbSyncManager.listDatabaseFiles(workspaceBaseDir).size
        val opts = listOf(
            DialogOption("PHP", "تشغيل PHP على $host:$port (${projectRoot.name})", "يوقف أي خادم سابق ويشغّل المشروع الحالي", badgeColor = 0xFF007ACC.toInt()),
            DialogOption("SYNC", "مزامنة مجلد database مع Termux ($dbCount ملف)", dbDir.absolutePath, badgeColor = 0xFF1F8A70.toInt()),
            DialogOption("SQL", "إدارة واستيراد ملفات مجلد database", "SQL / SQLite / DB", badgeColor = 0xFF4F5D95.toInt()),
            DialogOption("DUMP", "تصدير جميع قواعد MariaDB إلى database", "mariadb-dump آمن", badgeColor = 0xFF1F8A70.toInt()),
            DialogOption("DB", "عرض قواعد البيانات المحلية", "127.0.0.1:3306", badgeColor = 0xFF8A6FB0.toInt()),
            DialogOption("PKG", "تثبيت PHP + MariaDB وتفعيل allow-external-apps", "pkg install php mariadb", badgeColor = 0xFF2D6A4F.toInt()),
            DialogOption("COPY", "نسخ أمر تشغيل Termux PHP فقط", "Clipboard", badgeColor = 0xFF555555.toInt())
        )
        showStyledMenuDialog(
            title = "أتمتة Termux (RUN_COMMAND)",
            subtitle = "$projPath • :$port",
            items = opts,
            footerText = "تُستخدم أوامر قواعد البيانات محلياً على 127.0.0.1 فقط."
        ) { which ->
            when (which) {
                0 -> restartTermuxServerForCurrentProject()
                1 -> {
                    val res = dbSyncManager.syncProjectToCentralDb(projectRoot, workspaceBaseDir)
                    runTermuxDbSyncInteractive(dumpMariaDb = true, importSqlFile = null)
                    toast("تم حفظ ${res.copiedCount} ملف قاعدة ومزامنتها")
                }
                2 -> showDatabaseFolderDialog()
                3 -> runTermuxDbSyncInteractive(dumpMariaDb = true, importSqlFile = null)
                4 -> dispatchTermuxCommand(
                    "mariadb -h 127.0.0.1 -P 3306 -u root -e 'SHOW DATABASES;'; read -n 1 -s -r -p 'اضغط أي مفتاح للإغلاق'",
                    background = false
                )
                5 -> dispatchTermuxCommand(
                    "pkg update -y && pkg install php mariadb git -y && (grep -qxF 'allow-external-apps = true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties) && termux-reload-settings && echo 'Termux Ready!'",
                    background = false
                )
                else -> copyTermuxPhpCommand()
            }
        }
    }

    private fun showHiddenFoldersDialog() {
        val list = hiddenFolderPaths.toList()
        if (list.isEmpty()) {
            toast("لا توجد مجلدات مخفية حالياً")
            return
        }
        val opts = list.map { path ->
            val f = File(path)
            DialogOption("DIR", "إظهار: ${f.name}", path, badgeColor = 0xFFB89500.toInt())
        }
        showStyledMenuDialog(
            title = "المجلدات المخفية (${list.size})",
            subtitle = "Hidden Folders",
            items = opts,
            footerText = "إظهار الكل",
            onFooter = {
                hiddenFolderPaths.clear()
                savePreferences()
                renderExplorer()
                toast("تم إظهار جميع المجلدات")
            }
        ) { idx ->
            hiddenFolderPaths.remove(list[idx])
            savePreferences()
            renderExplorer()
        }
    }

    private fun makeFontStepperRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = borderedDrawable(colBg, colBorder, 7)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
            val lbl = TextView(this@MainActivity).apply {
                text = "حجم خط المحرر: ${editorFontSize.toInt()}sp"
                setTextColor(colText)
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val minus = miniActionBtn("−") {
                editorFontSize = (editorFontSize - 1f).coerceAtLeast(10f)
                lbl.text = "حجم خط المحرر: ${editorFontSize.toInt()}sp"
                applyEditorSettings(); savePreferences()
            }
            val plus = miniActionBtn("+") {
                editorFontSize = (editorFontSize + 1f).coerceAtMost(24f)
                lbl.text = "حجم خط المحرر: ${editorFontSize.toInt()}sp"
                applyEditorSettings(); savePreferences()
            }
            addView(lbl)
            addView(minus)
            addView(plus)
        }
    }

    private fun applyBottomBarsVisibility() {
        if (::nextScroll.isInitialized) {
            nextScroll.visibility = if (showSuggestionBar) View.VISIBLE else View.GONE
        }
        if (::symScroll.isInitialized) {
            symScroll.visibility = if (showSymbolToolbar) View.VISIBLE else View.GONE
        }
    }

    private fun recordCursorHistorySpot(line: Int, col: Int) {
        if (suppressCursorHistory || activeTabIndex < 0) return
        val last = cursorHistory.getOrNull(cursorHistoryIdx)
        if (last != null && last.tabIndex == activeTabIndex && kotlin.math.abs(last.line - line) < 3) return
        while (cursorHistory.size > cursorHistoryIdx + 1) {
            cursorHistory.removeAt(cursorHistory.lastIndex)
        }
        cursorHistory.add(CursorSpot(activeTabIndex, line, col))
        if (cursorHistory.size > 40) cursorHistory.removeAt(0)
        cursorHistoryIdx = cursorHistory.lastIndex
    }

    private fun showUndoRedoExtendedMenu() {
        val opts = listOf(
            DialogOption("↶", "تراجع خطوة واحدة", "Undo"),
            DialogOption("↶", "تراجع 5 خطوات", "Undo x5"),
            DialogOption("↷", "إعادة خطوة واحدة", "Redo"),
            DialogOption("⏮", "الرجوع للموضع السابق في السجل", "Previous cursor spot"),
            DialogOption("⏭", "التقدم للموضع التالي في السجل", "Next cursor spot"),
            DialogOption("↻", "إعادة تحميل الملف من القرص", "Reload from disk")
        )
        showStyledMenuDialog(
            title = "سجل التراجع والتنقل الموسّع",
            subtitle = tabs.getOrNull(activeTabIndex)?.file?.name,
            items = opts
        ) { which ->
            when (which) {
                0 -> if (codeEditor.canUndo()) codeEditor.undo()
                1 -> repeat(5) { if (codeEditor.canUndo()) codeEditor.undo() }
                2 -> if (codeEditor.canRedo()) codeEditor.redo()
                3 -> jumpCursorHistory(-1)
                4 -> jumpCursorHistory(1)
                5 -> if (activeTabIndex in tabs.indices) reloadTabFromDisk(activeTabIndex)
            }
            updateUndoRedoButtons()
        }
    }

    private fun jumpCursorHistory(step: Int) {
        val next = cursorHistoryIdx + step
        if (next !in cursorHistory.indices) {
            toast("وصلت إلى نهاية سجل المواضع")
            return
        }
        cursorHistoryIdx = next
        val spot = cursorHistory[next]
        suppressCursorHistory = true
        if (spot.tabIndex in tabs.indices && spot.tabIndex != activeTabIndex) {
            selectTab(spot.tabIndex)
        }
        val maxLine = (codeEditor.text.lineCount - 1).coerceAtLeast(0)
        val ln = spot.line.coerceIn(0, maxLine)
        val col = spot.col.coerceIn(0, codeEditor.text.getLine(ln).length)
        codeEditor.setSelection(ln, col)
        suppressCursorHistory = false
    }

    private fun miniActionBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(colText)
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = borderedDrawable(colTabInactive, colBorder, 5)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun activityIconBtn(icon: String, desc: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = icon
            contentDescription = desc
            textSize = 17f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                bottomMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun pillDrawable(fill: Int, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun topRoundedDrawable(fill: Int, radiusDp: Int): GradientDrawable {
        val r = dp(radiusDp).toFloat()
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }

    private fun borderedDrawable(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(1), stroke)
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }


    // -------------------------------------------------------------------------
    // Helpers: YwebGuide, Preview Identity Check, Termux Permission & Database Sync
    // -------------------------------------------------------------------------
    private fun defaultGuideDir(): File = File(workspaceBaseDir, "YwebGuide")

    private fun projectWorkspaceId(dir: File): String {
        val canon = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
        return "${dir.name}_${canon.hashCode().toUInt().toString(16)}"
    }

    private fun ensureProjectIdFile(dir: File) {
        try {
            if (!dir.exists()) return
            val idFile = File(dir, ".yweb_ws_id")
            val expected = projectWorkspaceId(dir)
            if (!idFile.exists() || idFile.readText().trim() != expected) {
                idFile.writeText(expected)
            }
        } catch (_: Exception) {
        }
    }

    private fun parseTermuxEndpoint(): Triple<String, String, Int> {
        val cleanBase = termuxUrl.trim().trimEnd('/').ifEmpty { "http://127.0.0.1:8000" }
        val uri = Uri.parse(cleanBase)
        val host = uri.host?.ifBlank { "127.0.0.1" } ?: "127.0.0.1"
        val port = if (uri.port > 0) uri.port else 8000
        return Triple(cleanBase, host, port)
    }

    private fun resolvePreviewEntryRelativePath(activeFile: File?): String {
        val rootCanon = projectRoot.canonicalPath
        if (activeFile != null && activeFile.exists()) {
            val fileCanon = activeFile.canonicalPath
            val inProject = fileCanon == rootCanon || fileCanon.startsWith(rootCanon + File.separator)
            if (inProject) {
                val ext = activeFile.extension.lowercase()
                if (ext in setOf("html", "htm", "php")) {
                    return fileCanon.removePrefix(rootCanon).trimStart('/', '\\').replace('\\', '/')
                }
                val parentDir = activeFile.parentFile
                if (parentDir != null && parentDir.canonicalPath.startsWith(rootCanon)) {
                    val localPhp = File(parentDir, "index.php")
                    val localHtml = File(parentDir, "index.html")
                    val relDir = parentDir.canonicalPath.removePrefix(rootCanon).trim('/', '\\').replace('\\', '/')
                    if (localHtml.exists()) return if (relDir.isEmpty()) "index.html" else "$relDir/index.html"
                    if (localPhp.exists()) return if (relDir.isEmpty()) "index.php" else "$relDir/index.php"
                }
            }
        }
        return when {
            File(projectRoot, "index.html").exists() -> "index.html"
            File(projectRoot, "index.php").exists() -> "index.php"
            else -> "index.html"
        }
    }

    private fun fetchTextUrl(urlStr: String, timeoutMs: Int = 700): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun requestTermuxRunPermissionIfNeeded(onGranted: () -> Unit): Boolean {
        if (!gitSyncManager.isTermuxInstalled()) {
            toast("تطبيق Termux غير مثبّت")
            return false
        }
        if (gitSyncManager.hasTermuxRunPermission()) return true
        pendingTermuxAction = onGranted
        ActivityCompat.requestPermissions(
            this,
            arrayOf(GitSyncManager.TERMUX_RUN_PERMISSION),
            termuxPermReqCode
        )
        return false
    }

    private fun dispatchTermuxCommand(cmd: String, background: Boolean = false) {
        if (!gitSyncManager.isTermuxInstalled()) {
            copyToClipboard("TermuxCmd", cmd)
            toast("Termux غير مثبّت؛ تم نسخ الأمر للحافظة")
            return
        }
        if (!requestTermuxRunPermissionIfNeeded { dispatchTermuxCommand(cmd, background) }) {
            return
        }
        val (ok, reason) = gitSyncManager.runTermuxCommandDetailed(cmd, background)
        if (ok) {
            if (!background) toast("تم إرسال الأمر إلى Termux")
        } else {
            copyToClipboard("TermuxCmd", cmd)
            val msg = when (reason) {
                "NO_PERMISSION" -> "يلزم منح صلاحية RUN_COMMAND؛ تم نسخ الأمر"
                else -> "تعذر تشغيل Termux تلقائياً (فعّل allow-external-apps = true)؛ تم نسخ الأمر"
            }
            toast(msg)
        }
    }

    private fun restartTermuxServerForCurrentProject() {
        ensureProjectIdFile(projectRoot)
        val (_, host, port) = parseTermuxEndpoint()
        val cmd = gitSyncManager.buildPhpServerCommand(projectRoot, host, port, startMariaDb = true)
        dispatchTermuxCommand(cmd, background = false)
    }

    private fun syncDatabaseFilesAndMaybeTermux(silent: Boolean) {
        if (!::dbSyncManager.isInitialized || !::projectRoot.isInitialized) return
        val res = dbSyncManager.syncProjectToCentralDb(projectRoot, workspaceBaseDir)
        if (!silent) toast("تم حفظ ${res.copiedCount} ملف في YwebWorkspace/database")
        if (res.copiedCount > 0) maybeAutoTriggerTermuxDbSync()
    }

    private fun maybeAutoTriggerTermuxDbSync() {
        if (!autoSyncDbWithTermux) return
        if (!gitSyncManager.isTermuxInstalled() || !gitSyncManager.hasTermuxRunPermission()) return
        if (!dbSyncManager.shouldTriggerAutoSync(15_000L)) return
        val cmd = dbSyncManager.buildTermuxSyncCommand(workspaceBaseDir, importSqlFile = null, dumpMariaDb = false, interactivePause = false)
        gitSyncManager.runTermuxCommandDetailed(cmd, background = true)
    }

    private fun runTermuxDbSyncInteractive(dumpMariaDb: Boolean, importSqlFile: File?) {
        val cmd = dbSyncManager.buildTermuxSyncCommand(workspaceBaseDir, importSqlFile = importSqlFile, dumpMariaDb = dumpMariaDb, interactivePause = true)
        dispatchTermuxCommand(cmd, background = false)
    }

    private fun showDatabaseFolderDialog() {
        val dbDir = dbSyncManager.ensureDatabaseDir(workspaceBaseDir)
        val files = dbSyncManager.listDatabaseFiles(workspaceBaseDir)
        val opts = mutableListOf(
            DialogOption("SYNC", "مزامنة الآن مع Termux (آمن)", "نسخ أحدث + تصدير MariaDB", badgeColor = 0xFF1F8A70.toInt()),
            DialogOption("SAVE", "نسخ قواعد المشروع الحالي إلى database", projectRoot.name, badgeColor = 0xFF007ACC.toInt()),
            DialogOption("COPY", "نسخ أمر المزامنة للحافظة", "Clipboard", badgeColor = 0xFF555555.toInt())
        )
        files.forEach { f ->
            val ext = f.extension.uppercase()
            val kb = ((f.length() + 1023L) / 1024L)
            opts.add(DialogOption(ext.take(4), f.name, "$kb KB • انقر للاستيراد أو النسخ للمشروع", badgeColor = 0xFF4F5D95.toInt()))
        }
        showStyledMenuDialog(
            title = "مجلد database (${files.size})",
            subtitle = dbDir.absolutePath,
            items = opts
        ) { which ->
            when (which) {
                0 -> runTermuxDbSyncInteractive(dumpMariaDb = true, importSqlFile = null)
                1 -> syncDatabaseFilesAndMaybeTermux(silent = false)
                2 -> {
                    val cmd = dbSyncManager.buildTermuxSyncCommand(workspaceBaseDir, importSqlFile = null, dumpMariaDb = true, interactivePause = false)
                    copyToClipboard("DbSyncCmd", cmd)
                    toast("تم نسخ أمر مزامنة قاعدة البيانات")
                }
                else -> {
                    val chosen = files[which - 3]
                    val isSql = chosen.extension.equals("sql", ignoreCase = true)
                    val actions = mutableListOf(
                        DialogOption("COPY", "نسخ إلى المشروع الحالي (${projectRoot.name})", chosen.name, badgeColor = 0xFF007ACC.toInt())
                    )
                    if (isSql) {
                        actions.add(DialogOption("SQL", "استيراد إلى MariaDB في Termux", "127.0.0.1:3306", badgeColor = 0xFF1F8A70.toInt()))
                        actions.add(DialogOption("EDIT", "فتح وتحرير الملف داخل Y-web", chosen.name, badgeColor = 0xFF4F5D95.toInt()))
                    }
                    showStyledMenuDialog(
                        title = chosen.name,
                        subtitle = chosen.absolutePath,
                        items = actions
                    ) { actIdx ->
                        when (actIdx) {
                            0 -> {
                                try {
                                    val dest = dbSyncManager.copyDbFileToProject(chosen, projectRoot)
                                    renderExplorer()
                                    toast("تم نسخ ${dest.name} إلى ${projectRoot.name}")
                                } catch (e: Exception) {
                                    toast("فشل النسخ: ${e.message}")
                                }
                            }
                            1 -> if (isSql) runTermuxDbSyncInteractive(dumpMariaDb = false, importSqlFile = chosen)
                            2 -> if (isSql) openFileInTab(chosen)
                        }
                    }
                }
            }
        }
    }

    private fun closeTabsMatchingPath(oldCanon: String, isDir: Boolean) {
        val prefix = oldCanon + File.separator
        val toRemove = tabs.indices.filter { idx ->
            val tc = try { tabs[idx].file.canonicalPath } catch (_: Exception) { tabs[idx].file.absolutePath }
            tc == oldCanon || (isDir && tc.startsWith(prefix))
        }.sortedDescending()
        for (idx in toRemove) {
            tabs[idx].dirty = false
            externalUriByTempPath.remove(try { tabs[idx].file.canonicalPath } catch (_: Exception) { tabs[idx].file.absolutePath })
            tabs.removeAt(idx)
        }
        if (tabs.isEmpty()) {
            activeTabIndex = -1
            isProgrammaticEdit = true
            codeEditor.setText("")
            isProgrammaticEdit = false
            updateExternalBannerForActiveTab()
            renderTabs()
        } else {
            selectTab(activeTabIndex.coerceIn(0, tabs.lastIndex))
        }
        updateProjectChip()
        updateUndoRedoButtons()
    }

    private fun updateExternalBannerForActiveTab() {
        if (!::externalFileBanner.isInitialized || !::externalFileBannerText.isInitialized) return
        val tab = tabs.getOrNull(activeTabIndex)
        if (tab == null) {
            isExternalFileOpened = false
            externalSourceUri = null
            externalFileBanner.visibility = View.GONE
            return
        }
        val canon = try { tab.file.canonicalPath } catch (_: Exception) { tab.file.absolutePath }
        val rootCanon = try { projectRoot.canonicalPath } catch (_: Exception) { projectRoot.absolutePath }
        val extUri = externalUriByTempPath[canon]
        val outside = extUri != null || (!canon.startsWith(rootCanon + File.separator) && canon != rootCanon)
        isExternalFileOpened = outside
        externalSourceUri = extUri
        if (outside) {
            externalFileBanner.visibility = View.VISIBLE
            val cleanName = tab.file.name.removePrefix("external_")
            externalFileBannerText.text = if (extUri != null) "ملف خارجي (Open With): $cleanName" else "ملف خارج المشروع: $cleanName"
        } else {
            externalFileBanner.visibility = View.GONE
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
