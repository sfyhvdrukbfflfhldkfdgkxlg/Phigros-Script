"""Optional source signatures for the native Phira import batch."""
from r17_hooks import edit_method, replace_once


def apply_source_reuse(root):
    assets = root / 'smali_classes6/io/github/phiscript/assets'
    owner = 'Lio/github/phiscript/assets/PhiraImportDecoder;'
    cache = 'Lio/github/phiscript/assets/PhiraSourceReuse;'
    result = 'Lio/github/phiscript/assets/PhiraImportData;'
    stream = 'Ljava/io/InputStream;Ljava/lang/String;'
    original = 'decode(' + stream + ')' + result
    extended = 'decodeCached(' + stream + cache + ')' + result
    source = 'fromSource([BLjava/util/Map;Ljava/lang/String;Ljava/util/Map;)' + result

    def decoder(method):
        # Preserve decode() for all callers outside importFiles(). p3 is the
        # current batch only and is never held in global or thread-local state.
        method = replace_once(method, original, extended)
        for target, args in [('single', 'v0, v7, v3, v7'), ('package', 'v2, v4, v0, v12')]:
            call = '    invoke-direct {v1, ' + args + '}, ' + owner + '->' + source
            method = replace_once(method, call, f'''    move-object/from16 v8, p3
    if-eqz v8, :normalize_{target}
    invoke-virtual {{v8, {args}}}, {cache}->lookup([BLjava/util/Map;Ljava/lang/String;Ljava/util/Map;){result}
    move-result-object v8
    if-eqz v8, :normalize_{target}
    return-object v8

    :normalize_{target}
{call}''')
        return f'''.method public final {original}
    .locals 1
    const/4 v0, 0x0
    invoke-virtual {{p0, p1, p2, v0}}, {owner}->{extended}
    move-result-object v0
    return-object v0
.end method

''' + method

    path = assets / 'PhiraImportDecoder.smali'
    text = edit_method(path.read_text('utf8'), '.method public final ' + original, decoder)
    path.write_text(text, encoding='utf8')

    def imported(method):
        # R20 already uses v30 for parsed charts. The restored records are
        # available in v9. v8 is free at the call until the source hash is set.
        method = replace_once(method, '    .locals 31', '    .locals 32')
        old = '    .line 61\n    .local v9, "old":Ljava/util/List;'
        method = replace_once(method, old, old + f'''
    new-instance v0, {cache}
    invoke-direct {{v0, v5, v9}}, {cache}-><init>(Landroid/content/Context;Ljava/util/List;)V
    move-object/16 v31, v0''')
        method = replace_once(method, '    invoke-virtual {v15, v7, v14}, ' + owner + '->' + original,
                              f'''    move-object/from16 v8, v31
    invoke-virtual {{v15, v7, v14, v8}}, {owner}->{extended}''')
        marker = '    .local v19, "id":Ljava/lang/String;'
        method = replace_once(method, marker, marker + f'''
    move-object/from16 v2, v31
    move-object/from16 v0, v19
    invoke-virtual {{v2, v0}}, {cache}->remember(Ljava/lang/String;)V''')
        encode = '    invoke-virtual {v0}, Lorg/json/JSONObject;->toString()Ljava/lang/String;'
        return replace_once(method, encode, f'''    move-object/from16 v4, v31
    invoke-virtual {{v4, v0}}, {cache}->annotate(Lorg/json/JSONObject;)V
{encode}''')

    path = assets / 'PhiraLibrary$Companion.smali'
    text = edit_method(path.read_text('utf8'), '.method public final declared-synchronized importFiles(Landroid/content/Context;Ljava/util/List;Lkotlin/jvm/functions/Function1;)Lio/github/phiscript/assets/PhiraLibrary;', imported)
    path.write_text(text, encoding='utf8')
