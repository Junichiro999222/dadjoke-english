package io.github.junichiro999222.ika;

import org.json.JSONObject;

/** ChatGPTのページに渡す小さなJavaScript。ページの作りが変わったら、ここだけ直せばよい。 */
final class Page {
    // 目印の名前は変わりやすいので、入力欄を囲むいちばん近い「ボタンが2つ以上ある場所」から探す
    private static final String FIND = "var d=document,box=d.querySelector('#prompt-textarea')||d.querySelector('main [contenteditable=\"true\"],main textarea,form textarea,[contenteditable=\"true\"],textarea'),"
            + "area=box;while(area&&area.querySelectorAll('button').length<2)area=area.parentElement;"
            + "var bs=area?[].slice.call(area.querySelectorAll('button')).filter(function(b){return b.offsetWidth>0}):[],"
            + "name=function(b){return (b.getAttribute('data-testid')||'')+' '+(b.getAttribute('aria-label')||'')+' '+b.id},"
            + "has=function(re){return bs.filter(function(b){return re.test(name(b))})[0]},"
            + "stop=d.querySelector('[data-testid=\"stop-button\"]')||has(/stop|停止|中止/i);";

    /** ボタンと発言の目印だけを書き出す（文章は含めない）。ページの作りが変わったときの調査用。 */
    static final String SHAPE = "(function(){" + FIND + "return bs.map(function(b){return '['+name(b)+' '+b.type+(b.disabled?' off':'')+']'}).join('')+' box='+(box?box.tagName+'#'+box.id:'')"
            + "})()";

    /** 質問文に必ず入れる言葉。ページには発言の目印がないので、これで自分の質問を見つける。 */
    static final String MARK = "日本語で短く分かりやすく教えて";
    private static final String MINE = "var m='" + MARK + "',mine=[].slice.call(document.querySelectorAll('body *')).filter(function(e){"
            + "return !/^(SCRIPT|STYLE|TEXTAREA|TITLE)$/.test(e.tagName)&&!e.closest('form')&&e.offsetWidth>0&&e.textContent.indexOf(m)>=0&&![].some.call(e.children,function(k){return k.textContent.indexOf(m)>=0})});";

    /** 最後の質問のすぐ次にあるもの（＝答え）の先頭を見せる。 */
    static final String SHOW = "(function(){" + MINE + "var e=mine[mine.length-1];if(!e)return 'no question';"
            + "while(e&&e!=document.body){var n=e.nextElementSibling;while(n&&!(n.offsetHeight>8&&n.textContent.trim().length>1&&!n.querySelector('textarea,[contenteditable=\"true\"]')))n=n.nextElementSibling;"
            + "if(n){n.style.scrollMarginTop='64px';n.scrollIntoView({block:'start'});return 'answer '+n.tagName+' '+n.textContent.trim().length+' y='+Math.round(n.getBoundingClientRect().top)}e=e.parentElement}return 'no answer'})()";

    /** busy=考え中、ready=待機中、load=まだ読み込み中 */
    static final String STATE = "(function(){" + FIND + "return stop?'busy':box?'ready':'load'})()";

    /** 今の会話の入力欄に書く。typed=書けた、busy=まだ考え中、none=入力欄がない */
    static String type(String q) {
        return "(function(t){" + FIND + "if(stop)return 'busy';if(!box)return 'none';box.focus();"
                + "if(box.tagName=='TEXTAREA'){Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(box,t);box.dispatchEvent(new Event('input',{bubbles:true}))}"
                + "else{d.execCommand('selectAll');d.execCommand('insertText',false,t)}"
                + "return (box.value||box.textContent||'').length>0?'typed':'none'})(" + JSONObject.quote(q) + ")";
    }

    /** 送信ボタンを押す。sent=押した、wait=まだ押せない */
    static final String SEND = "(function(){" + FIND + "var b=d.querySelector('[data-testid=\"send-button\"]')||d.querySelector('#composer-submit-button')||has(/send|submit|送信/i)||bs.filter(function(b){return b.type=='submit'})[0];"
            + "if(!b||b.disabled||b.getAttribute('aria-disabled')=='true')return 'wait';b.click();if(box)box.blur();return 'sent'})()";

    /** この会話で送った質問の数（動作確認用） */
    static final String COUNT = "(function(){" + MINE + "return mine.length})()";
}
