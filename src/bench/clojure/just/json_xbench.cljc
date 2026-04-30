(ns just.json-xbench
  (:require [just.json :as json]))

#?(:lpy (import os [time :refer [perf_counter]]))

(defn- now-ms []
  #?(:clj  (System/currentTimeMillis)
     :cljr (System.Environment/TickCount64)
     :cljs (js/Date.now)
     :lpy  (* 1000.0 (perf_counter))
     :jank (/ (clojure.core-native/current-time) 1000000.0)))

(defn- run-for-ms [ms f]
  (let [deadline (+ (now-ms) ms)]
    (loop [n 0]
      (f)
      (if (< (now-ms) deadline)
        (recur (inc n))
        n))))

(defn -main [& [op path]]
  (let [op      (or op "read")
        path    (or path
                    #?(:clj  (System/getenv "BENCH_FILE")
                       :cljr (System.Environment/GetEnvironmentVariable "BENCH_FILE")
                       :cljs (aget js/process.env "BENCH_FILE")
                       :lpy  (get os/environ "BENCH_FILE")))
        content #?(:cljs (-> (js/require "fs") (.readFileSync path "utf8"))
                   :default (slurp path))
        mb      (/ (count content) (* 1024.0 1024.0))
        value   (json/read-str content)
        work-fn (case op
                  "read"  #(json/read-str content)
                  "write" #(json/write-str value))]
    (run-for-ms 3000 work-fn)
    (let [t0      (now-ms)
          n       (run-for-ms 5000 work-fn)
          elapsed (/ (- (now-ms) t0) 1000.0)]
      (println #?(:cljs    (.toFixed (/ (* n mb) elapsed) 1)
                  :jank    (str (/ (* n mb) elapsed))
                  :default (format "%.1f" (/ (* n mb) elapsed)))))))

#?(:lpy  (apply -main *command-line-args*)
   :jank (apply -main *command-line-args*))
