package br.com.flavio.cyberbreach.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import br.com.flavio.cyberbreach.R
import br.com.flavio.cyberbreach.databinding.BottomSheetTokenPickerBinding
import br.com.flavio.cyberbreach.model.CanonicalHexCodes
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class TokenPickerBottomSheet(
    private val row: Int,
    private val col: Int,
    private val currentCode: String,
    private val onSelected: (String) -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetTokenPickerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTokenPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvPickerTitle.text = "CÉLULA L${row + 1} · C${col + 1}"

        val dp = resources.displayMetrics.density
        for (code in CanonicalHexCodes.ALL) {
            val btn = TextView(requireContext()).apply {
                text = code
                textSize = 20f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                val isCurrent = code == currentCode
                setBackgroundResource(
                    if (isCurrent) R.drawable.bg_chip_selected else R.drawable.bg_secondary_button
                )
                setTextColor(
                    ContextCompat.getColor(
                        requireContext(),
                        if (isCurrent) R.color.text_on_yellow else R.color.cyber_cyan
                    )
                )
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (58 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
                }
                layoutParams = lp
                setOnClickListener {
                    onSelected(code)
                    dismiss()
                }
            }
            binding.tokenGrid.addView(btn)
        }

        binding.btnClearCell.setOnClickListener {
            onSelected("")
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
