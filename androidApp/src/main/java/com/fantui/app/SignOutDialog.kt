package com.fantui.app

import android.app.Dialog
import android.os.Bundle
import androidx.fragment.app.DialogFragment

internal class SignOutDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = ConfirmationDialog(
        requireContext(),
        getString(R.string.account_logout_question),
        primary = ConfirmationDialog.Action(getString(R.string.account_stay_signed_in)) { dismiss() },
        secondary = ConfirmationDialog.Action(getString(R.string.account_logout_confirm)) {
            dismiss()
            parentFragmentManager.setFragmentResult(TAG, Bundle.EMPTY)
        },
    )

    companion object {
        const val TAG = "confirm_sign_out"
    }
}
