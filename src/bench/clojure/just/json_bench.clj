(ns just.json-bench
  (:require [criterium.core    :as crit]
            [just.json          :as just]
            [cheshire.core      :as cheshire]
            [clojure.data.json  :as data-json]
            [clojure.java.io    :as io]))

;;; fixtures

(def fixture-dir
  (or (System/getenv "BENCH_FIXTURE_DIR")
      (str (System/getProperty "user.home")
           "/mirror/github.com/miloyip/nativejson-benchmark/data")))

(defn- fixture-path [name]
  (str fixture-dir "/" name))

(def fixtures
  [["twitter"       (fixture-path "twitter.json")]
   ["citm_catalog"  (fixture-path "citm_catalog.json")]
   ["canada"        (fixture-path "canada.json")]])

(defn- file-mb ^double [path]
  (/ (.length (io/file path)) (* 1024.0 1024.0)))

;;; bench helpers

(defn- bench-mean-sec [f]
  (-> (crit/quick-benchmark* f {}) :mean first))

(defn- mbps [mean-sec path]
  (/ (file-mb path) mean-sec))

(defn- format-mbps [x]
  (format "%.1f" x))

;;; runners

(defn- bench-read [json-str path]
  {:just      (mbps (bench-mean-sec #(just/read-str json-str))          path)
   :cheshire  (mbps (bench-mean-sec #(cheshire/parse-string json-str))  path)
   :data-json (mbps (bench-mean-sec #(data-json/read-str json-str))     path)})

(defn- bench-write [value path]
  {:just      (mbps (bench-mean-sec #(just/write-str value))               path)
   :cheshire  (mbps (bench-mean-sec #(cheshire/generate-string value))     path)
   :data-json (mbps (bench-mean-sec #(data-json/write-str value))          path)})

;;; table

(defn- print-row [label & cells]
  (apply printf (str "%-16s" (apply str (repeat (count cells) " %12s")) "\n")
         label cells))

(defn -main [& _]
  (println "\nBenchmarking read-str  (MB/s, higher is better)\n")
  (print-row "fixture" "just.json" "cheshire" "data.json")
  (print-row "-------" "---------" "--------" "---------")
  (doseq [[label path] fixtures]
    (let [s (slurp path)
          r (bench-read s path)]
      (print-row label
                 (format-mbps (:just r))
                 (format-mbps (:cheshire r))
                 (format-mbps (:data-json r)))))

  (println "\nBenchmarking write-str  (MB/s, higher is better)\n")
  (print-row "fixture" "just.json" "cheshire" "data.json")
  (print-row "-------" "---------" "--------" "---------")
  (doseq [[label path] fixtures]
    (let [value (just/read-str (slurp path))
          r     (bench-write value path)]
      (print-row label
                 (format-mbps (:just r))
                 (format-mbps (:cheshire r))
                 (format-mbps (:data-json r)))))
  (println))
