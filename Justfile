suite_dir := "$HOME/mirror/github.com/nst/JSONTestSuite/test_parsing"
project_dir := justfile_directory()

test:
    clojure -M:test -m cognitect.test-runner -d src/test/clojure

bench:
    clojure -M:bench

# just profile [read|write] [twitter|citm_catalog|canada]
profile op="read" fixture="citm_catalog":
    clojure -M:profile {{op}} {{fixture}}

fixture_dir := "$HOME/mirror/github.com/miloyip/nativejson-benchmark/data"

xbench:
    #!/usr/bin/env bash
    set -euo pipefail
    fixtures=("twitter" "citm_catalog" "canada")
    runtimes=("clj" "bb" "nbb" "cljr" "basilisp" "jank")
    for op in read write; do
      for fixture in "${fixtures[@]}"; do
        file="{{fixture_dir}}/${fixture}.json"
        for rt in "${runtimes[@]}"; do
          result=$(bin/xbench-${rt} "$op" "$file" 2>/dev/null) || result="err"
          echo "$rt $op $fixture $result"
        done
      done
    done | bin/xbench-report

suite:
    clojure -M:suite {{suite_dir}}

jank := "$HOME/mirror/github.com/jank-lang/jank/compiler+runtime/build/jank"
jank_runner := justfile_directory() + "/src/test/jank/json_parse_file.jank"
jank_flags := "--module-path src/main/clojure -I src/main/cpp"

suite-jank:
    parallel --will-cite bin/jank-parse-one ::: {{suite_dir}}/*.json | bin/suite-report

suite-nbb:
    parallel --will-cite bin/nbb-parse-one ::: {{suite_dir}}/*.json | bin/suite-report

suite-bb:
    parallel --will-cite bin/bb-parse-one ::: {{suite_dir}}/*.json | bin/suite-report

suite-cljr:
    parallel --will-cite bin/cljr-parse-one ::: {{suite_dir}}/*.json | bin/suite-report

suite-basilisp:
    parallel --will-cite bin/basilisp-parse-one ::: {{suite_dir}}/*.json | bin/suite-report
