"""Reuse the normalized JSON tree while keeping source, size and timing validation."""
def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Unexpected R15 parser instruction: " + old)
    return text.replace(old, new)


def apply(decoded):
    companion = decoded / "smali_classes7/io/github/phiscript/engine/Chart$Companion.smali"
    parser = decoded / "smali_classes6/io/github/phiscript/assets/PhiraChartParser.smali"
    text = companion.read_text(encoding="utf-8")
    string = "Ljava/lang/String;"
    obj = "Lorg/json/JSONObject;"
    chart = "Lio/github/phiscript/engine/Chart;"
    owner = "Lio/github/phiscript/engine/Chart$Companion;"
    start = text.index(".method public final parse(" + string + ")" + chart)
    end = text.index(".end method", start) + len(".end method")
    wrapper = text[start:end]
    # Retain the existing try/finally that clears pending block areas on both paths.
    direct = wrapper.replace("parse(" + string, "parseNormalized(" + obj).replace(
        "parseImpl(" + string, "parseImpl(" + obj)
    construct = """    new-instance v0, Lorg/json/JSONObject;
    invoke-direct {v0, p1}, Lorg/json/JSONObject;-><init>(Ljava/lang/String;)V
    invoke-direct {p0, v0}, """
    original = once(wrapper, "    invoke-direct {p0, p1}, " + owner, construct + owner)
    original = once(original, "parseImpl(" + string, "parseImpl(" + obj)
    text = text[:start] + original + "\n\n" + direct + text[end:]
    text = once(text, ".method private final parseImpl(" + string, ".method private final parseImpl(" + obj)
    text = once(text, '.param p1, "json"    # ' + string, '.param p1, "json"    # ' + obj)
    text = once(text, """    new-instance v1, Lorg/json/JSONObject;

    invoke-direct {v1, v0}, Lorg/json/JSONObject;-><init>(Ljava/lang/String;)V""", "    move-object v1, v0")
    companion.write_text(text, encoding="utf-8")

    text = parser.read_text(encoding="utf-8")
    # v7 holds the validated tree. Its former zero assignment was an unused
    # Kotlin debug local. The returned string still goes to the package writer.
    text = once(text, """    const/4 v7, 0x0

    invoke-virtual {v5}, Ljava/lang/String;->length()I""",
                "    invoke-virtual {v5}, Ljava/lang/String;->length()I")
    text = once(text, "invoke-virtual {v6, v5}, " + owner + "->parse(" + string + ")" + chart,
                "invoke-virtual {v6, v7}, " + owner + "->parseNormalized(" + obj + ")" + chart)
    parser.write_text(text, encoding="utf-8")
