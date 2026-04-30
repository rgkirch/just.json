(ns just.json
  (:require [clojure.string :as str]))

#?(:jank (cpp/raw "#include <just_json.hpp>"))

(defn- char-int
  "Returns the integer code point of c, portably across runtimes."
  [c]
  #?(:clj  (int c)
     :cljr (int c)
     :lpy  (ord c)
     :cljs (.charCodeAt (str c) 0)
     :jank (cpp/just_json.char_to_int c)))

(defn- int-char
  "Returns the character for Unicode code point n, portably across runtimes."
  [n]
  #?(:clj  (char n)
     :cljr (char n)
     :lpy  (chr n)
     :cljs (js/String.fromCodePoint n)
     :jank (cpp/just_json.int_to_char n)))

;;; ---- predicates (no state dependency) ----

(defn- whitespace?
  "True for the four JSON whitespace characters: space, tab, newline, carriage return."
  [c]
  (case c (\space \tab \newline \return) true false))

(defn- digit?
  "True for ASCII decimal digit characters 0–9."
  [c]
  (case c (\0 \1 \2 \3 \4 \5 \6 \7 \8 \9) true false))

(def ^:private escape-chars
  {\\ \\ \" \" \/ \/ \b \backspace \f \formfeed \n \newline \r \return \t \tab})

;;; ---- parser constructors ----
;;;
;;; Each constructor takes its dependencies and returns a function of i
;;; (the current index into the input string).

(defn- make-skip-ws
  "Returns a fn [i] → i' that advances past any leading whitespace."
  [peek adv]
  (fn skip-ws [i]
    (loop [i i]
      (let [c (peek i)]
        (if (and c (whitespace? c))
          (recur (adv i))
          i)))))

(defn- make-read-hex4
  "Returns a fn [i] → [code-point i'] that reads exactly 4 hex digits."
  [peek adv parse-error]
  (fn read-hex4 [i]
    (loop [i i n 0 cnt 0]
      (if (= cnt 4)
        [n i]
        (let [c (peek i)]
          (when-not c (parse-error i "Unexpected end in unicode escape"))
          (let [digit (case c
                        (\0 \1 \2 \3 \4 \5 \6 \7 \8 \9) (- (char-int c) (char-int \0))
                        (\a \b \c \d \e \f)               (+ 10 (- (char-int c) (char-int \a)))
                        (\A \B \C \D \E \F)               (+ 10 (- (char-int c) (char-int \A)))
                        (parse-error i (str "Invalid hex digit: " c)))]
            (recur (adv i) (+ (* n 16) digit) (inc cnt))))))))

(defn- make-read-escape
  "Returns a fn [i] → [char i'] that reads one escape sequence after the backslash."
  [peek adv parse-error read-hex4]
  (fn read-escape [i]
    (let [esc (peek i)]
      (cond
        (nil? esc) (parse-error i "Unexpected end after backslash")
        (= esc \u) (let [[cp i2] (read-hex4 (adv i))]
                     [(int-char cp) i2])
        :else      (if-let [ch (escape-chars esc)]
                     [ch (adv i)]
                     (parse-error i (str "Unknown escape: \\" esc)))))))

(defn- make-read-string-chars
  "Returns a fn [i] → [string i'] that reads string content after the opening quote, consuming the closing quote."
  [peek adv parse-error read-escape]
  (fn read-string-chars [i]
    (loop [i i buf (transient [])]
      (let [c (peek i)]
        (cond
          (nil? c) (parse-error i "Unterminated string")
          (= c \") [(apply str (persistent! buf)) (adv i)]
          (= c \\) (let [[ch i2] (read-escape (adv i))]
                     (recur i2 (conj! buf ch)))
          :else    (do
                     (when (< (char-int c) 0x20)
                       (parse-error i (str "Unescaped control character: " (char-int c))))
                     (recur (adv i) (conj! buf c))))))))

(defn- make-read-json-string
  "Returns a fn [i] → [string i'] that reads a quoted JSON string including both quotes."
  [adv read-string-chars]
  (fn read-json-string [i]
    (read-string-chars (adv i))))

(defn- make-read-digits
  "Returns a fn [i acc] → [acc' i'] that appends a run of decimal digit characters to acc."
  [peek adv]
  (fn read-digits [i acc]
    (loop [i i acc acc]
      (let [c (peek i)]
        (if (and c (digit? c))
          (recur (adv i) (conj! acc c))
          [acc i])))))

(defn- make-read-int
  "Returns a fn [i acc] → [acc' i'] that reads the integer part of a number, rejecting leading zeros."
  [peek adv parse-error read-digits]
  (fn read-int [i acc]
    (let [c (peek i)]
      (when (nil? c) (parse-error i "Expected digit"))
      (if (= c \0)
        (let [i2 (adv i)]
          (when (digit? (peek i2))
            (parse-error i2 "Leading zeros are not allowed"))
          [(conj! acc c) i2])
        (do
          (when-not (digit? c)
            (parse-error i (str "Expected digit, got: " c)))
          (read-digits i acc))))))

(defn- make-read-frac
  "Returns a fn [i acc] → [acc' i' frac?] that reads an optional fractional part (.digits)."
  [peek adv parse-error read-digits]
  (fn read-frac [i acc]
    (if (= (peek i) \.)
      (let [acc2       (conj! acc \.)
            cnt        (count acc2)
            [acc3 i2]  (read-digits (adv i) acc2)]
        (when (= (count acc3) cnt)
          (parse-error i "Expected digit(s) after decimal point"))
        [acc3 i2 true])
      [acc i false])))

(defn- make-read-exp
  "Returns a fn [i acc] → [acc' i' exp?] that reads an optional exponent (e/E [+/-] digits)."
  [peek adv parse-error read-digits]
  (fn read-exp [i acc]
    (if (case (peek i) (\e \E) :yes nil)
      (let [i2          (adv i)
            sign        (peek i2)
            [i3 acc2]   (if (case sign (\+ \-) :yes nil)
                          [(adv i2) (conj! (conj! acc \e) sign)]
                          [i2 (conj! acc \e)])
            cnt         (count acc2)
            [acc3 i4]   (read-digits i3 acc2)]
        (when (= (count acc3) cnt)
          (parse-error i3 "Expected digit(s) in exponent"))
        [acc3 i4 true])
      [acc i false])))

(defn- make-read-number
  "Returns a fn [i] → [number i'] that reads a complete JSON number as Long or Double."
  [peek adv read-int read-frac read-exp]
  (fn read-number [i]
    (let [[neg? i1]        (if (= (peek i) \-)
                             [true (adv i)]
                             [false i])
          acc0             (if neg? (conj! (transient []) \-) (transient []))
          [acc1 i2]        (read-int i1 acc0)
          [acc2 i3 frac?]  (read-frac i2 acc1)
          [acc3 i4 exp?]   (read-exp i3 acc2)
          s                (apply str (persistent! acc3))]
      (if (or frac? exp?)
        [#?(:clj (Double/parseDouble s) :cljr (Double/Parse s) :lpy (float s) :cljs (js/parseFloat s) :jank (parse-double s)) i4]
        [#?(:clj (Long/parseLong s)     :cljr (Int64/Parse s)  :lpy (int s)   :cljs (js/parseInt s 10) :jank (parse-long s))  i4]))))

(defn- make-read-literal
  "Returns a fn [i literal value] → [value i'] that matches literal at i using subs on the closed-over input string."
  [s adv-n parse-error]
  (let [slen (count s)]
    (fn read-literal [i literal value]
      (let [n   (count literal)
            end (+ i n)]
        (if (and (<= end slen) (= (subs s i end) literal))
          [value (adv-n i n)]
          (parse-error i (str "Invalid token near: " (subs s i (min end slen)))))))))

;;; ---- iterative parser constructors ----
;;;
;;; Stack frames:
;;;   [:array acc]        - collecting array elements
;;;   [:object acc]       - about to parse an object key
;;;   [:object-val acc k] - have key k, about to parse value

(defn- make-integrate-array
  "Returns a fn [val i frame rest-stack] → [mode i' stack val'] called after each array element is parsed."
  [peek adv skip-ws parse-error]
  (fn integrate-array [val i frame rest-stack]
    (let [new-acc (conj (second frame) val)
          i2      (skip-ws i)
          c       (peek i2)]
      (case c
        \] [:done (adv i2) rest-stack new-acc]
        \, [:parse (skip-ws (adv i2)) (conj rest-stack [:array new-acc]) nil]
        (parse-error i2 (str "Expected ',' or ']' in array, got: " c))))))

(defn- make-integrate-object-key
  "Returns a fn [val i frame rest-stack] → [mode i' stack val'] called after an object key is parsed; consumes the colon."
  [peek adv skip-ws parse-error]
  (fn integrate-object-key [val i frame rest-stack]
    (let [i2 (skip-ws i)
          c  (peek i2)]
      (when (not= c \:)
        (parse-error i2 (str "Expected ':' after object key, got: " c)))
      [:parse (skip-ws (adv i2)) (conj rest-stack [:object-val (second frame) val]) nil])))

(defn- make-integrate-object-val
  "Returns a fn [val i frame rest-stack] → [mode i' stack val'] called after an object value is parsed."
  [peek adv skip-ws parse-error]
  (fn integrate-object-val [val i frame rest-stack]
    (let [new-acc (assoc (second frame) (nth frame 2) val)
          i2      (skip-ws i)
          c       (peek i2)]
      (case c
        \} [:done (adv i2) rest-stack new-acc]
        \, (let [i3 (skip-ws (adv i2))
                 c3 (peek i3)]
             (when (not= c3 \")
               (parse-error i3 (str "Expected string key, got: " c3)))
             [:parse i3 (conj rest-stack [:object new-acc]) nil])
        (parse-error i2 (str "Expected ',' or '}' in object, got: " c))))))

(defn- make-integrate
  "Returns a fn [val i stack] → [mode i' stack' val'] that dispatches to the appropriate integrate fn based on the top stack frame."
  [integrate-array integrate-object-key integrate-object-val]
  (fn integrate [val i stack]
    (if (empty? stack)
      [:done i stack val]
      (let [frame      (peek stack)
            rest-stack (pop stack)]
        (case (first frame)
          :array      (integrate-array      val i frame rest-stack)
          :object     (integrate-object-key val i frame rest-stack)
          :object-val (integrate-object-val val i frame rest-stack))))))

(defn- make-parse-value
  "Returns a fn [i] → [value i'] that iteratively parses a complete JSON value using an explicit continuation stack."
  [peek adv skip-ws parse-error
                         read-json-string read-literal read-number integrate]
  (fn parse-value [initial-i]
    (loop [i     (skip-ws initial-i)
           stack []
           mode  :parse
           val   nil]
      (if (= mode :parse)
        (let [c (peek i)]
          (cond
            (nil? c) (parse-error i "Unexpected end of input")
            (= c \") (let [[v i2] (read-json-string i)]
                       (recur i2 stack :got v))
            (= c \[) (let [i2 (skip-ws (adv i))]
                       (if (= (peek i2) \])
                         (recur (adv i2) stack :got [])
                         (recur i2 (conj stack [:array []]) :parse nil)))
            (= c \{) (let [i2 (skip-ws (adv i))
                           c2 (peek i2)]
                       (if (= c2 \})
                         (recur (adv i2) stack :got {})
                         (do (when (not= c2 \")
                               (parse-error i2 (str "Expected string key, got: " c2)))
                             (recur i2 (conj stack [:object {}]) :parse nil))))
            (= c \t) (let [[v i2] (read-literal i "true"  true)]  (recur i2 stack :got v))
            (= c \f) (let [[v i2] (read-literal i "false" false)] (recur i2 stack :got v))
            (= c \n) (let [[v i2] (read-literal i "null"  nil)]   (recur i2 stack :got v))
            (case c (\- \0 \1 \2 \3 \4 \5 \6 \7 \8 \9) :yes nil)
            (let [[v i2] (read-number i)] (recur i2 stack :got v))
            :else (parse-error i (str "Unexpected character: " c))))
        (let [[next-mode i2 stack2 val2] (integrate val i stack)]
          (if (= next-mode :done)
            (if (empty? stack2)
              [val2 i2]
              (recur i2 stack2 :got val2))
            (recur i2 stack2 :parse nil)))))))

;;; ---- writer ----

(defn- escape-char
  "Returns the JSON escape sequence string for c if it requires escaping, else nil."
  [c]
  (case c
    \"        "\\\""
    \\        "\\\\"
    \newline  "\\n"
    \return   "\\r"
    \tab      "\\t"
    \backspace "\\b"
    \formfeed "\\f"
    nil))

(defn- write-string
  "Serializes s to a JSON string literal with surrounding quotes and escape sequences applied."
  [s]
  (loop [i   0
         len (count s)
         acc (list \")]
    (if (= i len)
      (apply str (reverse (cons \" acc)))
      (let [c  (nth s i)
            acc (if-let [esc (escape-char c)]
                  (cons esc acc)
                  (cons c acc))]
        (recur (inc i) len acc)))))

(declare write-value)

(defn- write-kv
  "Serializes a map entry [k v] to a JSON key:value pair; keywords are converted to their name."
  [[k v]]
  (str (write-string (if (keyword? k) (name k) (str k))) ":" (write-value v)))

(defn- write-array
  "Serializes a sequential collection to a JSON array string."
  [xs]
  (str "[" (str/join "," (map write-value xs)) "]"))

(defn- write-object
  "Serializes a map to a JSON object string."
  [m]
  (str "{" (str/join "," (map write-kv m)) "}"))

(defn- write-value
  "Dispatches to the appropriate write fn based on x's type."
  [x]
  (cond
    (nil? x)        "null"
    (true? x)       "true"
    (false? x)      "false"
    (string? x)     (write-string x)
    (keyword? x)    (write-string (name x))
    (number? x)     (str x)
    (map? x)        (write-object x)
    (sequential? x) (write-array x)
    :else (throw (ex-info (str "Cannot write value: " (type x)) {:value x}))))

;;; ---- public API ----

(defn- make-parser
  "Builds all parser closures over input string s; returns a map of {:peek :done? :skip-ws :parse-error :parse-value}."
  [s]
  (let [len         (count s)
        peek        #?(:clj  (let [^String s s] (fn [i] (when (< i len) (.charAt s i))))
                        :default (fn [i] (when (< i len) (nth s i))))
        adv         inc
        adv-n       +
        done?       (fn [i] (>= i len))
        parse-error (fn [i msg] (throw (ex-info msg {:index i})))
        skip-ws     (make-skip-ws peek adv)
        read-hex4   (make-read-hex4 peek adv parse-error)
        read-escape (make-read-escape peek adv parse-error read-hex4)
        read-string-chars (make-read-string-chars peek adv parse-error read-escape)
        read-json-string  (make-read-json-string adv read-string-chars)
        read-digits (make-read-digits peek adv)
        read-int    (make-read-int peek adv parse-error read-digits)
        read-frac   (make-read-frac peek adv parse-error read-digits)
        read-exp    (make-read-exp peek adv parse-error read-digits)
        read-number (make-read-number peek adv read-int read-frac read-exp)
        read-literal      (make-read-literal s adv-n parse-error)
        integrate-array   (make-integrate-array peek adv skip-ws parse-error)
        integrate-obj-key (make-integrate-object-key peek adv skip-ws parse-error)
        integrate-obj-val (make-integrate-object-val peek adv skip-ws parse-error)
        integrate         (make-integrate integrate-array integrate-obj-key integrate-obj-val)
        parse-value (make-parse-value peek adv skip-ws parse-error
                                      read-json-string read-literal read-number integrate)]
    {:peek        peek
     :done?       done?
     :skip-ws     skip-ws
     :parse-error parse-error
     :parse-value parse-value}))

(defn read-str
  "Parse a JSON string. Returns the Clojure value."
  [s]
  (let [{:keys [peek done? skip-ws parse-error parse-value]} (make-parser s)
        [v i] (parse-value 0)
        i2    (skip-ws i)]
    (when-not (done? i2)
      (parse-error i2 (str "Unexpected content after JSON value: " (peek i2))))
    v))

(defn write-str
  "Serialize a Clojure value to a JSON string."
  [x]
  (write-value x))
