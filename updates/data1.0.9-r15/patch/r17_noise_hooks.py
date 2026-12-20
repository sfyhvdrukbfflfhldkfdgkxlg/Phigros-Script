"""Use the decoded chart tree for PEZ metadata, area validation and normalization."""
from r17_hooks import edit_method, replace_once


def apply_noise(root):
    directory = root / "smali_classes6/io/github/phiscript/assets"
    decoder = directory / "PhiraImportDecoder.smali"
    parser = directory / "PhiraChartParser.smali"
    owner = "Lio/github/phiscript/assets/PhiraChartParser;"
    text = decoder.read_text(encoding="utf-8")
    signature = "fromSource([BLjava/util/Map;Ljava/lang/String;)"
    extended = signature[:-1] + "Ljava/util/Map;)"
    # p4 is the existing bounded file map. The standalone reader already
    # supplies the empty map in v7. No package state survives the call.
    def from_source(method):
        method = replace_once(method, signature, extended)
        method = replace_once(method, '            ")",', '            "Ljava/util/Map;",\n            ")",')
        # v10 is the metadata tree. v9 previously kept its source string
        # alive until normalizeJson. Its only remaining use was that reparse.
        method = replace_once(method, '    .local v10, "root":Lorg/json/JSONObject;', '''    .local v10, "root":Lorg/json/JSONObject;
    .end local v9    # "source":Ljava/lang/String;
    move-object/from16 v9, p4
    invoke-static {v10, v9, v2, v0}, Lio/github/phiscript/assets/NoiseImportBridge;->prepareRoot(Lorg/json/JSONObject;Ljava/util/Map;Ljava/lang/String;[B)V''')
        return replace_once(method, "invoke-virtual {v4, v9, v6, v7}, " + owner + "->normalizeJson(Ljava/lang/String;D)",
                            "invoke-virtual {v4, v10, v6, v7}, " + owner + "->normalizeTree(Lorg/json/JSONObject;D)")
    text = edit_method(text, ".method private final " + signature, from_source)
    for regs, files in (("v1, v0, v7, v3","v7"),("v1, v2, v4, v0","v12")):
        target = "Lio/github/phiscript/assets/PhiraImportDecoder;->"
        text = replace_once(text, "invoke-direct {" + regs + "}, " + target + signature,
                            "invoke-direct {" + regs + ", " + files + "}, " + target + extended)
    decoder.write_text(text,encoding="utf-8")

    text = parser.read_text(encoding="utf-8")
    public = ".method public final normalizeJson(Ljava/lang/String;D)Ljava/lang/String;"
    tree = "normalizeTree(Lorg/json/JSONObject;D)Ljava/lang/String;"
    def normalize(method):
        # Retain the string API for raw imports and the full offset, schema,
        # length, and duration checks in the shared normalization routine.
        wrapper = public + """
    .locals 0
    invoke-virtual {p0, p1}, """ + owner + """->jsonObject$app_debug(Ljava/lang/String;)Lorg/json/JSONObject;
    move-result-object p1
    invoke-virtual {p0, p1, p2, p3}, """ + owner + "->" + tree + """
    move-result-object p1
    return-object p1
.end method

"""
        method = replace_once(method, public, ".method public final " + tree)
        method = replace_once(method, '.param p1, "text"    # Ljava/lang/String;', '.param p1, "root"    # Lorg/json/JSONObject;')
        method = replace_once(method, "invoke-virtual/range {p0 .. p1}, " + owner +
                              "->jsonObject$app_debug(Ljava/lang/String;)Lorg/json/JSONObject;\n\n    move-result-object v1",
                              "move-object/from16 v1, p1")
        return wrapper + method
    text = edit_method(text, public, normalize)
    parser.write_text(text,encoding="utf-8")
    return {"classes6.dex"}
