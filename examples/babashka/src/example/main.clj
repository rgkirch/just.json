(ns example.main
  (:require [just.json :as json]))

(def data {"name" "alice" "scores" [1 2 3] "active" true})

(defn -main [& _]
  (println (json/write-str data))
  (println (json/read-str (json/write-str data))))
