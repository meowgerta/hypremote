import dev.touchlink.pad.UpdatePolicy

fun updateChecks(){
    with(UpdatePolicy){
        check(valid("test-user/hypremote"))
        for(bad in listOf("https://github.com/x/y","x/../y","x/y?foo","x/y#frag","x/y/z")) check(!valid(bad))
        check(version("v0.10.0")!! > version("0.9.9")!!)
        check(version("v1.0.0")==version("1.0.0"))
        for(bad in listOf("1.0","0.1.2-rc","1.2.3/../../","1.01.0","1.2.1234567")) check(version(bad)==null)
        val digest="sha256:"+"a".repeat(64)
        check(validAsset(1024,digest))
        check(!validAsset(-1,digest) && !validAsset(67108865,digest))
        check(!validAsset(100,"") && !validAsset(100,digest+"0"))
        check(!sameSigner(emptySet<String>(),emptySet()))
        check(!sameSigner(setOf("release"),setOf("debug")))
        check(sameSigner(setOf("release"),setOf("release")))
    }
    println("Release version, source, asset and signer checks OK")
}
