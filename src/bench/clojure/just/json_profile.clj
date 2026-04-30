(ns just.json-profile
  (:require [clj-async-profiler.core :as prof]
            [just.json :as just]
            [clojure.java.io :as io]))

(def fixture-dir
  (or (System/getenv "BENCH_FIXTURE_DIR")
      (str (System/getProperty "user.home")
           "/mirror/github.com/miloyip/nativejson-benchmark/data")))

(defn- run-for-ms [ms f]
  (let [deadline (+ (System/currentTimeMillis) ms)]
    (loop [n 0]
      (f)
      (if (< (System/currentTimeMillis) deadline)
        (recur (inc n))
        n))))

(defn -main [& [op fixture]]
  (let [op       (or op "read")
        fixture  (or fixture "citm_catalog")
        path     (str fixture-dir "/" fixture ".json")
        _        (when-not (.exists (io/file path))
                   (println "File not found:" path)
                   (System/exit 1))
        json-str (slurp path)
        value    (just/read-str json-str)
        work-fn  (case op
                   "read"  #(just/read-str json-str)
                   "write" #(just/write-str value))]
    (println (str "Profiling " op " on " fixture ".json  (warming up ~5s) ..."))
    (run-for-ms 5000 work-fn)
    (println "Sampling CPU for ~15 seconds ...")
    (let [flamegraph (prof/profile {:event :cpu}
                      (run-for-ms 15000 work-fn))]
      (println "\nDone. Flame graph:" (str flamegraph))
      (try
        (println "Opening UI at http://localhost:9090  (Ctrl-C to stop)")
        (prof/serve-ui "localhost" 9090)
        (catch java.net.BindException _
          (println "Port 9090 already in use — UI already running, new results available there."))))))
