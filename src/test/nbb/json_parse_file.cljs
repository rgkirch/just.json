(ns just.json-parse-file
  (:require ["fs" :as fs]
            [just.json :as json]))

(let [path (.-JSON_FILE js/process.env)]
  (try
    (json/read-str (.toString (fs/readFileSync path)))
    (js/process.exit 0)
    (catch :default _
      (js/process.exit 1))))
