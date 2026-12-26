package com.example.domain

import android.content.Context
import com.example.data.Category
import com.example.util.PrefsBackupCodec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalCategoryPreferencesTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val cat = Category("x","Kucing","expense")
    private val other = Category("y","Jajan","expense")
    private val income = Category("z","Hadiah","income")
    private val list = listOf(cat, other, income)
    private fun pref(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test fun precedenceAndBoundaries() {
        val p = LocalCategoryPreferences(pref("first"))
        fun test(text: String) = p.suggest(list,"expense","kopi",text)
        assertNull(test("kopian 10rb"))
        assertNull(test("kucingan 10rb"))
        assertEquals("Kucing",test("beli pasir KUCING!"))
        p.learn(list,other,"Kopi")
        assertEquals("Jajan",test("kopi kucing 15rb"))
        p.setKeywords(cat.id,"kopi, kopi susu")
        assertEquals("Kucing",test("kopi 30rb"))
        p.setKeywords(other.id,"kopi")
        assertEquals("Kucing",test("kopi susu 40rb"))
        assertNull(p.suggest(list,"income","kopi","kopi susu 40rb"))
        assertNull(p.suggest(list,"expense","susu","kopi 40rb"))
    }

    @Test fun renameDeleteAndBackup() {
        val p = LocalCategoryPreferences(pref("source"))
        p.setKeywords(cat.id,"whiskas, ikan")
        p.learn(list,cat,"bakso")
        val copy = pref("restored")
        LocalCategoryPreferences(copy).setKeywords(other.id, "stale")
        PrefsBackupCodec.import(copy, PrefsBackupCodec.export(pref("source")), replaceLocalCategories = true)
        assertEquals("", LocalCategoryPreferences(copy).keywords(other.id))
        val restored = LocalCategoryPreferences(copy)
        val renamed = listOf(cat.copy(name="Hewan"))
        assertEquals("Hewan",restored.suggest(renamed,"expense","ikan","beli whiskas 5rb"))
        assertEquals("Hewan",restored.suggest(renamed,"expense","bakso","bakso 12k"))
        assertNull(restored.suggest(listOf(cat.copy(isDeleted=true)),"expense","bakso","bakso 12k"))
        restored.forget(cat.id)
        assertNull(restored.suggest(list,"expense","bakso","whiskas 5rb"))
        assertNull(LocalCategoryPreferences(pref("separate")).suggest(list,"expense","bakso","bakso 5rb"))
    }
}
