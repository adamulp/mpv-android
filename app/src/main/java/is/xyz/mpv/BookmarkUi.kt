package `is`.xyz.mpv

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.widget.CompoundButtonCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt

private val Int.dpPx: Int
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        this.toFloat(),
        android.content.res.Resources.getSystem().displayMetrics
    ).roundToInt()

private class GridSpacingDecoration(private val gapPx: Int) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        val half = gapPx / 2
        outRect.set(half, half, half, half)
    }
}

object BookmarkUi {
    private const val COLUMN_COUNT = 2
    private const val TILE_HEIGHT_DP = 64
    private const val GRID_GAP_DP = 8

    fun buildBookmarkView(
        context: Context,
        onPlay: (String) -> Unit,
        onChanged: () -> Unit,
        onExportRequest: (List<StreamBookmark>) -> Unit,
        onImportRequest: () -> Unit
    ): View {
        val outerPadding = GRID_GAP_DP.dpPx

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(outerPadding, outerPadding, outerPadding, 0)
        }

        val ioBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 6.dpPx
            }
        }

        val exportBtn = Button(context).apply {
            text = "Export"
            textSize = 12f
            setOnClickListener {
                val all = BookmarkStore.load(context)
                if (all.isNotEmpty()) {
                    showExportDialog(context, all, onExportRequest)
                }
            }
        }
        val importBtn = Button(context).apply {
            text = "Import"
            textSize = 12f
            setOnClickListener { onImportRequest() }
        }
        ioBar.addView(importBtn)
        ioBar.addView(exportBtn)
        root.addView(ioBar)

        val items = BookmarkStore.load(context)
        val recycler = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, COLUMN_COUNT)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            clipToPadding = false
            setPadding(0, 0, 0, outerPadding)
            addItemDecoration(GridSpacingDecoration(GRID_GAP_DP.dpPx))
            adapter = BookmarkAdapter(
                context = context,
                items = items,
                onPlay = onPlay,
                onChanged = onChanged
            )
        }

        root.addView(recycler)
        return root
    }

    fun showAddDialog(
        context: Context,
        existing: StreamBookmark? = null,
        prefillUri: String = "",
        defaultPinned: Boolean = false,
        onSaved: () -> Unit
    ) {
        val pad = 16.dpPx
        val white = Color.WHITE
        val hintGray = Color.parseColor("#B3FFFFFF")

        val nameInput = EditText(context).apply {
            hint = "Name (e.g. Cam 1)"
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(white)
            setHintTextColor(hintGray)
            backgroundTintList = ColorStateList.valueOf(white)
            setText(existing?.name ?: "")
        }
        val uriInput = EditText(context).apply {
            hint = "URI (e.g. rtsp://...)"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setTextColor(white)
            setHintTextColor(hintGray)
            backgroundTintList = ColorStateList.valueOf(white)
            setText(existing?.uri ?: prefillUri)
        }
        val pinBox = CheckBox(context).apply {
            text = "Pin to top"
            isChecked = existing?.pinned ?: defaultPinned
            setTextColor(white)
            CompoundButtonCompat.setButtonTintList(this, ColorStateList.valueOf(white))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(nameInput)
            addView(uriInput)
            addView(pinBox)
        }

        val titleText = if (existing != null) "Edit Bookmark" else "Save Bookmark"

        AlertDialog.Builder(context, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(titleText)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim()
                val uri = uriInput.text.toString().trim()
                if (name.isNotEmpty() && uri.isNotEmpty()) {
                    if (existing != null) {
                        BookmarkStore.update(
                            context,
                            existing.copy(name = name, uri = uri, pinned = pinBox.isChecked)
                        )
                    } else {
                        BookmarkStore.add(context, name = name, uri = uri, pinned = pinBox.isChecked)
                    }
                    onSaved()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showExportDialog(
        context: Context,
        bookmarks: List<StreamBookmark>,
        onExportRequest: (List<StreamBookmark>) -> Unit
    ) {
        val labels = bookmarks.map { it.name }.toTypedArray()
        val checked = BooleanArray(bookmarks.size) { false }

        AlertDialog.Builder(context, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Export Bookmarks")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Export") { _, _ ->
                val selected = bookmarks.filterIndexed { index, _ -> checked[index] }
                if (selected.isNotEmpty()) {
                    onExportRequest(selected)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private class BookmarkAdapter(
        private val context: Context,
        private val items: MutableList<StreamBookmark>,
        private val onPlay: (String) -> Unit,
        private val onChanged: () -> Unit
    ) : RecyclerView.Adapter<BookmarkAdapter.VH>() {

        class VH(val card: LinearLayout, val title: TextView) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(12.dpPx, 8.dpPx, 12.dpPx, 8.dpPx)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    TILE_HEIGHT_DP.dpPx
                )
            }

            val title = TextView(context).apply {
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }

            card.addView(title)
            return VH(card, title)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val bm = items[position]
            holder.title.text = if (bm.pinned) "★ ${bm.name}" else bm.name
            holder.card.setBackgroundColor(
                Color.parseColor(if (bm.pinned) "#5A3A6E" else "#3A3A3A")
            )

            holder.card.setOnClickListener { onPlay(bm.uri) }
            holder.card.setOnLongClickListener { view ->
                val menu = PopupMenu(context, view)
                menu.menu.add(0, 1, 0, if (bm.pinned) "Unpin from top" else "Pin to top")
                menu.menu.add(0, 2, 1, "Play")
                menu.menu.add(0, 3, 2, "Edit")
                menu.menu.add(0, 4, 3, "Delete")
                menu.setOnMenuItemClickListener { menuItem ->
                    when (menuItem.itemId) {
                        1 -> {
                            BookmarkStore.togglePin(context, bm.id)
                            onChanged()
                            true
                        }
                        2 -> {
                            onPlay(bm.uri)
                            true
                        }
                        3 -> {
                            showAddDialog(context, existing = bm, onSaved = onChanged)
                            true
                        }
                        4 -> {
                            BookmarkStore.delete(context, bm.id)
                            onChanged()
                            true
                        }
                        else -> false
                    }
                }
                menu.show()
                true
            }
        }
    }
}