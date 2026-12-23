package com.google.android.libraries.inputmethod.metadata;

import java.util.List;

/** Minimal unit-test stub matching Gboard's ActionDef key-data list field. */
public final class ActionDef {
    public final List<Object> d;

    public ActionDef(List<Object> keyDatas) {
        this.d = keyDatas;
    }
}
