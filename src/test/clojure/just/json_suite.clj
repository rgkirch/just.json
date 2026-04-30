(ns just.json-suite
  (:require [just.json :as json]
            [clojure.java.io :as io])
  (:gen-class))

(defn- prefix [filename]
  (cond
    (clojure.string/starts-with? filename "y_") :must-accept
    (clojure.string/starts-with? filename "n_") :must-reject
    (clojure.string/starts-with? filename "i_") :implementation-defined))

(defn- try-parse [file]
  (try
    (json/read-str (slurp file :encoding "UTF-8"))
    :accepted
    (catch Exception _
      :rejected)))

(defn -main [test-dir]
  (let [files  (->> (file-seq (io/file test-dir))
                    (filter #(clojure.string/ends-with? (.getName %) ".json"))
                    (sort-by #(.getName %)))
        results (for [f files
                      :let [name   (.getName f)
                            expect (prefix name)
                            actual (try-parse f)]]
                  {:file   name
                   :expect expect
                   :actual actual
                   :pass?  (case expect
                             :must-accept            (= actual :accepted)
                             :must-reject            (= actual :rejected)
                             :implementation-defined true)})
        by-expect (group-by :expect results)
        print-fails (fn [label rs]
                      (let [fails (remove :pass? rs)]
                        (when (seq fails)
                          (println (str "\nFAILED " label ":"))
                          (doseq [r fails]
                            (println (str "  " (:file r)
                                          " — expected " (name (:expect r))
                                          ", got " (name (:actual r))))))))]
    (print-fails "y_ (must accept)" (:must-accept by-expect))
    (print-fails "n_ (must reject)" (:must-reject by-expect))
    (let [total  (count results)
          passed (count (filter :pass? results))
          failed (- total passed)
          impl   (count (:implementation-defined by-expect))]
      (println (str "\n" passed "/" total " passed"
                    " (" impl " implementation-defined, always counted as pass)")
               (if (zero? failed) "✓" (str "— " failed " failed"))))))
