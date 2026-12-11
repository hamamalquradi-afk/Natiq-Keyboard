// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import helium314.keyboard.latin.ClipboardHistoryEntry

interface OnKeyEventListener {

    fun onKeyDown()

    fun onKeyUp(entry: ClipboardHistoryEntry)

}