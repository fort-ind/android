package com.fortind.zenith.ui.account

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fortind.zenith.account.ProfileForm
import com.fortind.zenith.auth.CurrentUser
import com.fortind.zenith.auth.ProfileField

class FieldRow(val id: Long, name: String, value: String) {
    val name = TextFieldState(name)
    val value = TextFieldState(value)
}

class ProfileFormState(private var base: CurrentUser) {
    val name = TextFieldState(base.name.orEmpty())
    val bio = TextFieldState(base.description.orEmpty())
    val location = TextFieldState(base.location.orEmpty())
    var birthday by mutableStateOf(base.birthday)
    val fields = mutableStateListOf<FieldRow>()
    var avatarUri by mutableStateOf<String?>(null)
    var bannerUri by mutableStateOf<String?>(null)

    private var nextId = 0L

    init {
        base.fields.forEach { addField(it.name, it.value) }
    }

    fun adopt(user: CurrentUser) {
        if (user.id != base.id) return
        val edit = toForm().diff(base)
        val previous = base
        base = user
        if (edit.name == null && user.name != previous.name) name.setTextAndPlaceCursorAtEnd(user.name.orEmpty())
        if (edit.description == null && user.description != previous.description) bio.setTextAndPlaceCursorAtEnd(user.description.orEmpty())
        if (edit.location == null && user.location != previous.location) location.setTextAndPlaceCursorAtEnd(user.location.orEmpty())
        if (edit.birthday == null) birthday = user.birthday
        if (edit.fields == null && user.fields != previous.fields) {
            fields.clear()
            user.fields.forEach { addField(it.name, it.value) }
        }
    }

    fun addField(name: String = "", value: String = "") {
        fields += FieldRow(nextId++, name, value)
    }

    fun removeField(id: Long) {
        fields.removeAll { it.id == id }
    }

    fun toForm(): ProfileForm = ProfileForm(
        name = name.text.toString(),
        description = bio.text.toString(),
        location = location.text.toString(),
        birthday = birthday,
        fields = fields.map { ProfileField(it.name.text.toString(), it.value.text.toString()) },
    )
}
