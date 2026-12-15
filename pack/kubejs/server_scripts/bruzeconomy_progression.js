// Copy into the modpack's kubejs/server_scripts, then reload and verify effective recipes.
// Intentionally does not modify companion repositories or remove private Numismatics trading.
ServerEvents.recipes(event => {
    for (const id of ["glock_17", "ak47"]) event.remove({id: "tacz:gun/" + id})
    for (const output of ['bruzfactions:claimblock','bruzfactions:large_claimblock','bruzterrain:prospector','bruzeconomy:market_display']) {
        event.remove({output: output})
    }
})
