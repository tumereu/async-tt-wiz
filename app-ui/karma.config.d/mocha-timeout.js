// wasmJsBrowserTest's per-test time limit. Mocha's default, 2 s, failed the first test that parses a card on a loaded machine:
// the first parse compiles every regex the parser's objects hold (about 1.7 s in the development build on a quiet machine,
// release 0.3.10's verify: CastLogTextTest; 0.3.9's: StackLineTest). 60 s, as kotlinx-coroutines-test's runTest allows: a
// hung test still fails within a minute. (The wasm Node tests, wasmJsNodeTest, run without a per-test limit.)
config.set({
    client: Object.assign({}, config.client, {
        mocha: Object.assign({}, config.client && config.client.mocha, { timeout: 60000 })
    })
});
