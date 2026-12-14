package com.drdisagree.diskgram.desktop

import java.io.File
import java.util.prefs.Preferences

internal data class ExplorerSettings(
    val label: String = "DiskGram",
    val filter: ExplorerFilter = ExplorerFilter(),
    val readOnly: Boolean = false,
    val mediaLetter: String = "",
    val continuous: Boolean = false,
    val shellMenu: Boolean = false,
    val shortcut: Boolean = false,
    val nativeFolder: Boolean = false,
    val root: String = "",
    val cacheGB: Int = 0,
    val cacheDays: Int = 7,
    val bandwidth: Int = 0,
    val links: List<FolderLink> = emptyList(),
    val startHour: Int = 0,
    val endHour: Int = 0
) {
    fun inWindow(hour: Int): Boolean = when {
        startHour == endHour -> true
        startHour < endHour -> hour in startHour until endHour
        else -> hour >= startHour || hour < endHour
    }

    fun save(p: Preferences) {
        require(safeSegment(label) && label.length <= 30)
        require(mediaLetter.isEmpty() || mediaLetter.matches(Regex("[D-Z]")))
        require(cacheGB in 0..9999 && bandwidth in 0..9999 && cacheDays in 1..365)
        require(startHour in 0..23 && endHour in 0..23)
        require(filter.days >= 0 && filter.minMB >= 0 && filter.minMinutes >= 0 && filter.minHeight >= 0)
        require(links.all { safeSegment(it.remote) && File(it.local).isAbsolute })
        p.put("label", label)
        p.putBoolean("gallery", filter.gallery)
        p.put("types", filter.kinds.joinToString(","))
        p.putInt("days", filter.days)
        p.putInt("minMB", filter.minMB)
        p.putInt("minHeight", filter.minHeight)
        p.putInt("minMinutes", filter.minMinutes)
        p.putBoolean("readOnly", readOnly)
        p.put("mediaLetter", mediaLetter)
        p.putBoolean("continuous", continuous)
        p.putBoolean("shellMenu",shellMenu)
        p.putBoolean("shortcut", shortcut)
        p.putBoolean("nativeFolder", nativeFolder)
        p.put("root", root)
        p.putInt("cacheGB", cacheGB)
        p.putInt("cacheDays", cacheDays)
        p.putInt("bandwidth", bandwidth)
        p.putInt("startHour", startHour)
        p.putInt("endHour", endHour)
        links.forEachIndexed { i, link ->
            p.put("local$i", link.local)
            p.put("remote$i", link.remote)
            p.put("mode$i", link.mode.name)
        }
        for (i in links.size until p.getInt("links",0)) {
            p.remove("local$i"); p.remove("remote$i"); p.remove("mode$i")
        }
        p.putInt("links", links.size)
        p.flush()
    }

    companion object {
        fun load(p: Preferences, profile: String) = ExplorerSettings(
            label = p.get("label", "DiskGram"),
            filter = ExplorerFilter(p.getBoolean("gallery",false),
                p.get("types","").split(',').filter { it.isNotEmpty() }.toSet(),
                p.getInt("days",0), p.getInt("minMB",0), p.getInt("minHeight",0), p.getInt("minMinutes",0)),
            readOnly = p.getBoolean("readOnly",false), mediaLetter = p.get("mediaLetter",""),
            shellMenu = p.getBoolean("shellMenu",false),
            continuous = p.getBoolean("continuous",false), shortcut = p.getBoolean("shortcut",false),
            nativeFolder = p.getBoolean("nativeFolder",false),
            root = p.get("root", File(System.getProperty("user.home"),"DiskGram/$profile").absolutePath),
            cacheGB = p.getInt("cacheGB",0), cacheDays = p.getInt("cacheDays",7),
            bandwidth = p.getInt("bandwidth",0), startHour = p.getInt("startHour",0), endHour = p.getInt("endHour",0),
            links = (0 until p.getInt("links",0)).map { i ->
                FolderLink(p.get("local$i",""),p.get("remote$i",""),LinkMode.valueOf(p.get("mode$i","BACKUP")))
            }
        )
    }
}
