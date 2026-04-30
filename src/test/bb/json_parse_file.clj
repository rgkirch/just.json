(ns just.json-parse-file
  (:require [just.json :as json]))

(try
  (json/read-str (slurp (System/getenv "JSON_FILE")))
  (System/exit 0)
  (catch Exception _
    (System/exit 1)))
