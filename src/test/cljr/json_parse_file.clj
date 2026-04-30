(ns just.json-parse-file
  (:require [just.json :as json]))

(try
  (json/read-str (slurp (Environment/GetEnvironmentVariable "JSON_FILE")))
  (Environment/Exit 0)
  (catch Exception _
    (Environment/Exit 1)))
