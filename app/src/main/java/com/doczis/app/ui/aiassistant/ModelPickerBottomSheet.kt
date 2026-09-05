package com.doczis.app.ui.aiassistant

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.R
import com.doczis.app.ai.model.AiModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class ModelPickerBottomSheet : BottomSheetDialogFragment() {

    private var selectedModelId: String = "gemini-3.6-flash"
    private var currentEffort: Int = 50
    private var onModelSelected: ((AiModel) -> Unit)? = null
    private var onEffortChanged: ((Int) -> Unit)? = null

    fun setSelection(modelId: String, effort: Int) {
        selectedModelId = modelId
        currentEffort = effort
    }

    fun setCallbacks(
        onModelSelected: (AiModel) -> Unit,
        onEffortChanged: (Int) -> Unit
    ) {
        this.onModelSelected = onModelSelected
        this.onEffortChanged = onEffortChanged
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.peekHeight = ViewGroup.LayoutParams.MATCH_PARENT
            }
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_model_picker, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val modelList = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.modelList)
        modelList.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext())
        modelList.adapter = ModelListAdapter(
            models = AiModel.AVAILABLE_MODELS,
            selectedId = selectedModelId,
            onSelect = { model ->
                selectedModelId = model.id
                onModelSelected?.invoke(model)
                dismiss()
            }
        )

        val slider = view.findViewById<SeekBar>(R.id.reasoningSlider)
        val effortLabel = view.findViewById<TextView>(R.id.effortLabel)
        val effortDesc = view.findViewById<TextView>(R.id.effortDescription)
        val effortLow = view.findViewById<TextView>(R.id.effortLow)
        val effortMed = view.findViewById<TextView>(R.id.effortMed)
        val effortHigh = view.findViewById<TextView>(R.id.effortHigh)

        slider.progress = currentEffort
        updateEffortUI(currentEffort, effortLabel, effortDesc, effortLow, effortMed, effortHigh)

        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    currentEffort = progress
                    updateEffortUI(progress, effortLabel, effortDesc, effortLow, effortMed, effortHigh)
                    onEffortChanged?.invoke(progress)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        effortLow.setOnClickListener { setEffortPreset(15, slider, effortLabel, effortDesc, effortLow, effortMed, effortHigh) }
        effortMed.setOnClickListener { setEffortPreset(50, slider, effortLabel, effortDesc, effortLow, effortMed, effortHigh) }
        effortHigh.setOnClickListener { setEffortPreset(85, slider, effortLabel, effortDesc, effortLow, effortMed, effortHigh) }
    }

    private fun setEffortPreset(
        value: Int,
        slider: SeekBar,
        label: TextView,
        desc: TextView,
        low: TextView,
        med: TextView,
        high: TextView
    ) {
        slider.progress = value
        currentEffort = value
        updateEffortUI(value, label, desc, low, med, high)
        onEffortChanged?.invoke(value)
    }

    private fun updateEffortUI(
        progress: Int,
        label: TextView,
        desc: TextView,
        low: TextView,
        med: TextView,
        high: TextView
    ) {
        when {
            progress <= 33 -> {
                label.text = "Low"
                desc.text = "Fast, precise responses — less creative variation"
                low.setBackgroundResource(R.drawable.bg_model_card_selected)
                low.setTextColor(requireContext().getColor(R.color.brand_green_dark))
                med.setBackgroundResource(R.drawable.bg_model_chip)
                med.setTextColor(requireContext().getColor(R.color.model_chip_text))
                high.setBackgroundResource(R.drawable.bg_model_chip)
                high.setTextColor(requireContext().getColor(R.color.model_chip_text))
            }
            progress <= 66 -> {
                label.text = "Medium"
                desc.text = "Balanced speed and depth for most tasks"
                low.setBackgroundResource(R.drawable.bg_model_chip)
                low.setTextColor(requireContext().getColor(R.color.model_chip_text))
                med.setBackgroundResource(R.drawable.bg_model_card_selected)
                med.setTextColor(requireContext().getColor(R.color.brand_green_dark))
                high.setBackgroundResource(R.drawable.bg_model_chip)
                high.setTextColor(requireContext().getColor(R.color.model_chip_text))
            }
            else -> {
                label.text = "High"
                desc.text = "Deeper reasoning — slower but more thorough"
                low.setBackgroundResource(R.drawable.bg_model_chip)
                low.setTextColor(requireContext().getColor(R.color.model_chip_text))
                med.setBackgroundResource(R.drawable.bg_model_chip)
                med.setTextColor(requireContext().getColor(R.color.model_chip_text))
                high.setBackgroundResource(R.drawable.bg_model_card_selected)
                high.setTextColor(requireContext().getColor(R.color.brand_green_dark))
            }
        }
    }

    private class ModelListAdapter(
        private val models: List<AiModel>,
        private val selectedId: String,
        private val onSelect: (AiModel) -> Unit
    ) : RecyclerView.Adapter<ModelListAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val modelCard: LinearLayout = view.findViewById(R.id.modelCard)
            val providerIcon: TextView = view.findViewById(R.id.providerIcon)
            val modelName: TextView = view.findViewById(R.id.modelName)
            val modelProvider: TextView = view.findViewById(R.id.modelProvider)
            val modelDescription: TextView = view.findViewById(R.id.modelDescription)
            val contextWindow: TextView = view.findViewById(R.id.contextWindow)
            val costLabel: TextView = view.findViewById(R.id.costLabel)
            val capabilitiesRow: LinearLayout = view.findViewById(R.id.capabilitiesRow)
            val checkIcon: ImageView = view.findViewById(R.id.checkIcon)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_model_picker, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val model = models[position]
            val isSelected = model.id == selectedId

            holder.providerIcon.text = model.providerIcon
            holder.modelName.text = model.name
            holder.modelProvider.text = model.provider
            holder.modelDescription.text = model.description
            holder.contextWindow.text = model.contextWindow
            holder.costLabel.text = model.costPer1M
            holder.checkIcon.visibility = if (isSelected) View.VISIBLE else View.GONE

            holder.modelCard.setBackgroundResource(
                if (isSelected) R.drawable.bg_model_card_selected
                else R.drawable.bg_model_card
            )

            holder.capabilitiesRow.removeAllViews()
            for (cap in model.capabilities) {
                val chip = TextView(holder.itemView.context).apply {
                    text = cap
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f)
                    setTextColor(holder.itemView.context.getColor(R.color.capability_chip_text))
                    setBackgroundResource(R.drawable.bg_capability_chip)
                    val hPad = (10 * holder.itemView.context.resources.displayMetrics.density).toInt()
                    val vPad = (4 * holder.itemView.context.resources.displayMetrics.density).toInt()
                    setPadding(hPad, vPad, hPad, vPad)
                    val margin = (4 * holder.itemView.context.resources.displayMetrics.density).toInt()
                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, margin, 0) }
                    layoutParams = params
                }
                holder.capabilitiesRow.addView(chip)
            }

            holder.modelCard.setOnClickListener { onSelect(model) }
        }

        override fun getItemCount() = models.size
    }

    companion object {
        const val TAG = "ModelPickerBottomSheet"
    }
}
