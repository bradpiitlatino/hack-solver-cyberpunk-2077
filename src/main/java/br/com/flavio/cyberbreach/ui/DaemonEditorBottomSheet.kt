package br.com.flavio.cyberbreach.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import br.com.flavio.cyberbreach.R
import br.com.flavio.cyberbreach.databinding.BottomSheetDaemonEditorBinding
import br.com.flavio.cyberbreach.model.CanonicalHexCodes
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class DaemonEditorBottomSheet(
    private val title: String,
    initialSequence: List<String>,
    private val allowDelete: Boolean,
    private val onSave: (List<String>) -> Unit,
    private val onDelete: () -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetDaemonEditorBinding? = null
    private val binding get() = _binding!!
    private val workingSeq = initialSequence.toMutableList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetDaemonEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvDaemonEditorTitle.text = title
        binding.btnDeleteDaemon.visibility = if (allowDelete) View.VISIBLE else View.GONE
        refreshSequenceLabel()

        val dp = resources.displayMetrics.density
        for (code in CanonicalHexCodes.ALL) {
            val btn = TextView(requireContext()).apply {
                text = code
                textSize = 18f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_secondary_button)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.cyber_cyan))
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (50 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
                }
                layoutParams = lp
                setOnClickListener {
                    if (workingSeq.size < 6) {
                        workingSeq.add(code)
                        refreshSequenceLabel()
                    } else {
                        Toast.makeText(requireContext(), "Máximo de 6 códigos por daemon.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            binding.daemonTokenGrid.addView(btn)
        }

        binding.btnBackspace.setOnClickListener {
            if (workingSeq.isNotEmpty()) {
                workingSeq.removeAt(workingSeq.lastIndex)
                refreshSequenceLabel()
            }
        }

        binding.btnDeleteDaemon.setOnClickListener {
            onDelete()
            dismiss()
        }

        binding.btnSaveDaemon.setOnClickListener {
            if (workingSeq.size < 2) {
                Toast.makeText(requireContext(), "Adicione pelo menos 2 códigos.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            onSave(workingSeq.toList())
            dismiss()
        }
    }

    private fun refreshSequenceLabel() {
        binding.tvCurrentSequence.text = if (workingSeq.isEmpty()) {
            "(vazio)"
        } else {
            workingSeq.joinToString("  ")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
