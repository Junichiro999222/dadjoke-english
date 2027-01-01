package io.github.junichiro999222.kaeru;

import org.json.JSONObject;

/** ChatGPTのページに渡す小さなJavaScript。ページの作りが変わったら、ここだけ直せばよい。 */
final class Page {
    private static final String FIND = "var d=document,stop=d.querySelector('[data-testid=\"stop-button\"]'),"
            + "box=d.querySelector('#prompt-textarea')||d.querySelector('main [contenteditable=\"true\"],main textarea,form textarea');";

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
    static final String SEND = "(function(){" + FIND + "var b=d.querySelector('[data-testid=\"send-button\"]')||d.querySelector('#composer-submit-button');"
            + "if(!b||b.disabled||b.getAttribute('aria-disabled')=='true')return 'wait';b.click();if(box)box.blur();return 'sent'})()";

    /** この会話で送った質問の数（動作確認用） */
    static final String COUNT = "document.querySelectorAll('[data-message-author-role=\"user\"]').length";
}
