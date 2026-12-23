package app.aaps.keys

import app.aaps.core.keys.interfaces.BooleanNonPreferenceKey

/**
 * App-wide non-preference keys that are not owned by a plugin.
 *
 * [FirstStartPolicy] reuses the key the legacy app wrote (`is_first_start_aaps`) so users who already
 * accepted the consent dialog do not get it again after upgrading; the value stays "true = not accepted".
 */
enum class PolicyBooleanNonKey(
    override val key: String,
    override val defaultValue: Boolean,
    override val exportable: Boolean = false
) : BooleanNonPreferenceKey {

    FirstStartPolicy("is_first_start_aaps", true),
}
