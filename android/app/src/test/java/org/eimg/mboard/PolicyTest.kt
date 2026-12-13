package org.eimg.mboard

import org.eimg.mboard.editor.fieldRules
import android.text.InputType.*
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    @Test fun sensitiveFieldsAreLiteral() {
        for (variation in listOf(TYPE_TEXT_VARIATION_PASSWORD, TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            assertTrue(fieldRules(TYPE_CLASS_TEXT or variation or TYPE_TEXT_FLAG_MULTI_LINE, 0).sensitive)
        }
        assertTrue(fieldRules(TYPE_CLASS_NUMBER or TYPE_NUMBER_VARIATION_PASSWORD, 0).sensitive)
        assertTrue(fieldRules(TYPE_CLASS_TEXT, IME_FLAG_NO_PERSONALIZED_LEARNING).sensitive)
        assertTrue(fieldRules(TYPE_NULL, 0).sensitive)
        assertFalse(fieldRules(TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE, 0).sensitive)
    }
}
