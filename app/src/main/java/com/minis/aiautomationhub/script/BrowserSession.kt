package com.minis.aiautomationhub.script

/**
 * Сессия локального браузера (WebView) для шагов Browser*.
 * Реализация на Android — WebView в отдельном потоке; в JVM-тестах — фейк.
 */
interface BrowserSession {
    /** Открыть URL и дождаться загрузки (с таймаутом). */
    fun open(url: String, timeoutMs: Long): HostResult
    /** Выполнить JS на странице, вернуть строковый результат (или null). */
    fun eval(js: String, timeoutMs: Long): String?
    /** Закрыть сессию и освободить ресурсы. */
    fun close()
}

/**
 * Хост, открывающий браузерные сессии. По умолчанию — нет (JVM/без Android).
 */
interface BrowserHost {
    fun openSession(): BrowserSession?
}

/** Заглушка: браузер недоступен (JVM-тесты без Android). */
object NoBrowserHost : BrowserHost {
    override fun openSession(): BrowserSession? = null
}

/**
 * Генераторы JS для браузерных шагов. Чистые функции — покрываются JVM-тестами.
 * Селекторы и тексты экранируются.
 */
object BrowserJs {

    /** Экранирование строки для embedding в JS-строку. */
    fun escapeJsString(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("</script>", "<\\/script>")
    }

    fun jsDocumentReady(): String =
        "(function(){return document.readyState==='complete'||document.readyState==='interactive';})()"

    fun jsWaitSelector(selector: String, timeoutMs: Long): String {
        val sel = escapeJsString(selector)
        return """
            (function(){
              var t0=Date.now();
              return new Promise(function(resolve){
                function check(){
                  var el=document.querySelector('$sel');
                  if(el){resolve('found');return;}
                  if(Date.now()-t0>=$timeoutMs){resolve('timeout');return;}
                  setTimeout(check,100);
                }
                check();
              });
            })()
        """.trimIndent()
    }

    fun jsClick(selector: String): String {
        val sel = escapeJsString(selector)
        return "(function(){var el=document.querySelector('$sel');if(!el){return 'not-found';}el.click();return 'ok';})()"
    }

    fun jsType(selector: String, text: String): String {
        val sel = escapeJsString(selector)
        val txt = escapeJsString(text)
        return """
            (function(){
              var el=document.querySelector('$sel');
              if(!el){return 'not-found';}
              el.focus();
              el.value='';
              el.value='$txt';
              el.dispatchEvent(new Event('input',{bubbles:true}));
              el.dispatchEvent(new Event('change',{bubbles:true}));
              return 'ok';
            })()
        """.trimIndent()
    }

    fun jsText(selector: String): String {
        val sel = escapeJsString(selector)
        return "(function(){var el=document.querySelector('$sel');return el?String(el.innerText||el.textContent||''):null;})()"
    }

    fun jsExists(selector: String): String {
        val sel = escapeJsString(selector)
        return "(function(){return !!document.querySelector('$sel');})()"
    }
}
