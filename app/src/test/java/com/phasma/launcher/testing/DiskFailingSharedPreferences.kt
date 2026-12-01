package com.phasma.launcher.testing

import android.content.SharedPreferences

/**
 * Behaves like Android's `SharedPreferencesImpl` when the disk write fails: `commit()` applies the
 * change in memory, then returns false (the memory is not rolled back). [failing] = false writes normally.
 */
class DiskFailingSharedPreferences(
    private val delegate: SharedPreferences = InMemorySharedPreferences(),
    var failing: Boolean = true,
) : SharedPreferences by delegate {

    override fun edit(): SharedPreferences.Editor = Editor(delegate.edit())

    private inner class Editor(private val inner: SharedPreferences.Editor) : SharedPreferences.Editor by inner {
        override fun putString(key: String, value: String?) = apply { inner.putString(key, value) }
        override fun remove(key: String) = apply { inner.remove(key) }
        override fun commit(): Boolean = inner.commit() && !failing
    }
}
