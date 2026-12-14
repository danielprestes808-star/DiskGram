package com.drdisagree.diskgram.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

internal class ExplorerMenu(root: File, private val tool: File, profile: String) : AutoCloseable {
    private val folder = root.canonicalPath
    private val id = digest(profile + folder.lowercase())
    private val hk = WinReg.HKEY_CURRENT_USER
    private fun key(verb: String) = "Software\\Classes\\*\\shell\\DiskGram-$id-$verb"
    private val labels = mapOf("PIN" to "Manter offline", "FREE" to "Liberar espaço", "STATUS" to "Ver disponibilidade", "THUMB" to "Gerar miniatura")
    fun install(continuous: Boolean) {
        require(tool.isFile)
        close()
        labels.forEach { (verb,label) ->
            if (continuous && verb == "FREE") return@forEach
            val path = key(verb)
            Advapi32Util.registryCreateKey(hk,path)
            Advapi32Util.registrySetStringValue(hk,path,"AppliesTo","System.ItemPathDisplay:~<\"$folder\\\"")
            Advapi32Util.registrySetStringValue(hk,path,"MUIVerb","DiskGram · $label")
            Advapi32Util.registrySetStringValue(hk,path,"MultiSelectModel","Single")
            Advapi32Util.registryCreateKey(hk,"$path\\command")
            Advapi32Util.registrySetStringValue(hk,"$path\\command","","\"${tool.absolutePath}\" $verb $id \"%1\"")
        }
    }

    override fun close() {
        labels.keys.forEach { verb ->
            val path = key(verb)
            for (entry in listOf("$path\\command",path)) {
                if (Advapi32Util.registryKeyExists(hk,entry)) Advapi32Util.registryDeleteKey(hk,entry)
            }
        }
    }
}
