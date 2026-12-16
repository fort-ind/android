package com.fortind.zenith.ui.account

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.fortind.zenith.auth.CurrentUser
import com.fortind.zenith.auth.ProfileField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileFormStateTest {
    private val opened = CurrentUser("me", "me", "Old", null, null, description = "bio", fields = listOf(ProfileField("a", "1")))
    private val changedElsewhere = opened.copy(name = "New", description = "new bio", location = "Delhi", birthday = "2000-01-02", fields = listOf(ProfileField("b", "2")))

    @Test
    fun untouchedFieldsFollowChangesMadeElsewhere() {
        val form = ProfileFormState(opened)

        form.adopt(changedElsewhere)

        assertEquals("New", form.name.text.toString())
        assertEquals("Delhi", form.location.text.toString())
        assertEquals("2000-01-02", form.birthday)
        assertEquals(listOf("b"), form.fields.map { it.name.text.toString() })
    }

    @Test
    fun editedFieldsKeepThePersonsTextAndSendOnlyThat() {
        val form = ProfileFormState(opened)
        form.bio.setTextAndPlaceCursorAtEnd("my edit")

        form.adopt(changedElsewhere)

        val edit = form.toForm().diff(changedElsewhere)
        assertEquals("my edit", form.bio.text.toString())
        assertEquals("my edit", edit.description?.value)
        assertNull(edit.name)
        assertNull(edit.location)
        assertNull(edit.fields)
    }

    @Test
    fun anotherAccountIsNeverAdopted() {
        val form = ProfileFormState(opened)

        form.adopt(changedElsewhere.copy(id = "other"))

        assertEquals("Old", form.name.text.toString())
    }
}
