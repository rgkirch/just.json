# just.json

Slow pure Clojure JSON parser/writer. No JVM dependencies. Runs on Clojure, babashka, nbb, jank, and ClojureCLR.

## API

```clojure
(require '[just.json :as json])

(json/read-str "[1, 2, 3]")      ;=> [1 2 3]
(json/write-str {:a 1 :b true}) ;=> "{\"a\":1,\"b\":true}"
```

Two functions: `read-str` and `write-str`.

## Running tests

Unit tests (Clojure JVM):

```
just test
```

[JSONTestSuite](https://github.com/nst/JSONTestSuite) conformance (requires the suite at `~/mirror/github.com/nst/JSONTestSuite`):

```
just suite        # Clojure JVM
just suite-bb     # babashka
just suite-nbb    # nbb (ClojureScript/Node)
just suite-jank   # jank
just suite-cljr   # ClojureCLR
```

All five runtimes pass all 283 required tests (`y_` must-accept and `n_` must-reject).

## Implementation-defined behaviour

The suite's 35 `i_` files are implementation-defined. Results vary by runtime:

| Case                            | Clojure / bb / nbb / cljr        | jank   |
|---------------------------------|----------------------------------|--------|
| Overflowing floats (`1e309`)    | accept — produces `Infinity`     | reject |
| Overflowing integers            | reject                           | reject |
| Invalid UTF-8 / lone surrogates | accept — JVM strings are lenient | reject |
| Raw UTF-16 / BOM                | reject                           | reject |
