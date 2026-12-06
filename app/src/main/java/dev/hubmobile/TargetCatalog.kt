package dev.hubmobile

/** Read declarative target lists only. Never evaluate remote JavaScript. */
internal object TargetCatalog {
    private val assignment=Regex("""\b(?:const|let|var)\s+targets\s*=\s*\[""")
    private val files=Regex("""\bfiles\s*:\s*\[([^\]]*)\]""")
    private val quoted=Regex("""["']([^"'\r\n\\]{1,160})["']""")
    private val generated=Regex("""(?i)^(auto[\s_-]*eq(?:\s+target)?|equalized|eq result|custom|uploaded|upload|flat)$""")
    fun allowed(name:String)=name.isNotBlank()&&name.length<=160&&name.none{it=='/'||it=='\\'||it.isISOControl()}&&name!="."&&name!=".."&&!generated.matches(name.trim())&&!name.trim().startsWith("∆")&&!name.trim().startsWith("Δ")&&!name.contains("Delta",ignoreCase=true)&&!name.startsWith("Custom Tilt",ignoreCase=true)
    /** Prefer the normal Squiglink target suffix; also accept explicitly named TXT files. */
    fun fileStems(name:String):List<String>{
        val exact=name.trim().removeSuffix(".txt")
        val label=exact.removeSuffix(" Target")
        require(allowed(label))
        return if(name.endsWith(".txt")||exact.endsWith(" Target"))listOf(exact,label).distinct() else listOf(label+" Target",exact).distinct()
    }
    fun names(script:String):List<String>{
        val match=assignment.find(script)?:return emptyList()
        val start=match.range.last
        var depth=0;var quote=' ';var escape=false;var end=-1
        for(i in start until script.length){
            val c=script[i]
            if(quote!=' '){
                if(escape){escape=false;continue}
                if(c=='\\'){escape=true;continue}
                if(c==quote)quote=' '
            }else if(c=='\''||c=='"'||c=='\u0060')quote=c
            else if(c=='[')depth++
            else if(c==']'){depth--;if(depth==0){end=i;break}}
        }
        if(end<0)return emptyList()
        val block=script.substring(start,end+1)
        return files.findAll(block).flatMap{quoted.findAll(it.groupValues[1])}.map{it.groupValues[1].trim()}.filter{allowed(it)}.distinct().take(200).toList()
    }
}
