/* Configurable evdev mappings for the Book Cover Keyboard. No Android dependencies. */
#ifndef S8_KEYMAP_MAPPING_H
#define S8_KEYMAP_MAPPING_H

#include <stddef.h>
#include <stdint.h>
#include <string.h>

/* Linux evdev key codes (not Android KEYCODE values). */
enum { KM_ESC = 1, KM_TAB = 15, KM_CTRL = 29, KM_ALT = 56, KM_CAPS = 58 };
#define KM_KEY_MAX 767
#define KM_KEY_COUNT (KM_KEY_MAX + 1)
#define KM_MAX_RULES 64
#define KM_HOLD_MS 20
#define KM_TAP_MS 300

typedef void (*km_emit_fn)(void *context, int code, int value);

enum km_rule_type { KM_SINGLE, KM_DUAL };
struct km_rule {
    int source, tap, modifier;
    enum km_rule_type type;
};
struct km_config {
    struct km_rule rules[KM_MAX_RULES];
    unsigned count;
};
struct km_dual_state {
    int active, used;
    int64_t since;
};
struct keymap {
    struct km_config config;
    struct km_dual_state dual[KM_MAX_RULES];
    unsigned char down[KM_KEY_COUNT];
    unsigned refs[KM_KEY_COUNT];
    km_emit_fn emit;
    void *context;
};

static inline void km_default_config(struct km_config *config) {
    *config = (struct km_config){0};
    config->rules[0] = (struct km_rule){KM_CAPS, KM_ESC, KM_CTRL, KM_DUAL};
    config->rules[1] = (struct km_rule){KM_ESC, KM_CAPS, 0, KM_SINGLE};
    config->rules[2] = (struct km_rule){KM_TAB, KM_TAB, KM_ALT, KM_DUAL};
    config->count = 3;
}

static inline int km_is_modifier(int code) {
    return code == 29 || code == 97 || code == 42 || code == 54 ||
           code == 56 || code == 100 || code == 125 || code == 126;
}

/* Parse ASCII decimal without accepting signs, whitespace or integer overflow. */
static inline int km_parse_code(const char **cursor, int *code) {
    const char *p = *cursor;
    int n = 0;
    if (*p < '0' || *p > '9') return -1;
    do {
        int digit = *p++ - '0';
        if (n > (KM_KEY_MAX - digit) / 10) return -1;
        n = n * 10 + digit;
    } while (*p >= '0' && *p <= '9');
    if (n == 0) return -1;
    *cursor = p;
    *code = n;
    return 0;
}

/* Transactional: on failure config is unchanged and error describes the problem. */
static inline int km_parse_config(struct km_config *config, const char *text,
                                  const char **error) {
    struct km_config parsed = {0};
    const char *p = text;
    const char *why = "invalid mapping syntax or key code (expected 1..767)";
    if (error) *error = NULL;
    if (!p || p[0] != 'v' || p[1] != '1') {
        why = "mapping must start with v1";
        goto fail;
    }
    p += 2;
    while (*p) {
        struct km_rule rule = {0};
        if (*p++ != ';' || !*p) goto fail;
        if (parsed.count == KM_MAX_RULES) {
            why = "too many mapping rules (maximum 64)";
            goto fail;
        }
        if (km_parse_code(&p, &rule.source) < 0 || *p++ != ',') goto fail;
        for (unsigned i = 0; i < parsed.count; i++) {
            if (parsed.rules[i].source == rule.source) {
                why = "duplicate mapping source";
                goto fail;
            }
        }
        if (*p == 's') rule.type = KM_SINGLE;
        else if (*p == 'd') rule.type = KM_DUAL;
        else goto fail;
        p++;
        if (*p++ != ',' || km_parse_code(&p, &rule.tap) < 0) goto fail;
        if (rule.type == KM_DUAL) {
            if (*p++ != ',' || km_parse_code(&p, &rule.modifier) < 0) goto fail;
            if (!km_is_modifier(rule.modifier)) {
                why = "dual-role hold must be a Ctrl, Shift, Alt or Meta modifier";
                goto fail;
            }
        }
        if (*p && *p != ';') goto fail;
        parsed.rules[parsed.count++] = rule;
    }
    *config = parsed;
    return 0;
fail:
    if (error) *error = why;
    return -1;
}

/* Parse the complete CLI before doing any I/O. test_name is NULL by default. */
struct km_options {
    const char *test_name;
    struct km_config config;
};
static inline int km_parse_options(struct km_options *options, int argc,
                                   char *const argv[], const char **error) {
    struct km_options parsed = {0};
    const char *map_text = NULL;
    int have_map = 0;
    if (error) *error = NULL;
    for (int i = 1; i < argc; i++) {
        int is_name = strcmp(argv[i], "--test-name") == 0;
        int is_map = strcmp(argv[i], "--map-config") == 0;
        if ((!is_name && !is_map) || (is_name && parsed.test_name) ||
            (is_map && have_map) || i + 1 >= argc || !argv[i + 1][0] ||
            strncmp(argv[i + 1], "--", 2) == 0) {
            if (error) *error = "unknown, missing or duplicate option";
            return -1;
        }
        if (is_name) parsed.test_name = argv[++i];
        else { have_map = 1; map_text = argv[++i]; }
    }
    if (have_map) {
        if (km_parse_config(&parsed.config, map_text, error) < 0) return -1;
    } else {
        km_default_config(&parsed.config);
    }
    *options = parsed;
    return 0;
}

/* Add all synthetic outputs to an existing EV_KEY bitmap of at least 768 bits. */
static inline void km_add_output_capabilities(const struct km_config *config,
                                               unsigned char *keys) {
    for (unsigned i = 0; i < config->count; i++) {
        const struct km_rule *r = &config->rules[i];
        keys[r->tap / 8] |= (unsigned char)(1u << (r->tap % 8));
        if (r->type == KM_DUAL)
            keys[r->modifier / 8] |= (unsigned char)(1u << (r->modifier % 8));
    }
}

static inline void km_init_config(struct keymap *m, const struct km_config *config,
                                  km_emit_fn emit, void *context) {
    *m = (struct keymap){0};
    m->config = *config;
    m->emit = emit;
    m->context = context;
}

/* Backwards-compatible default initialization. */
static inline void km_init(struct keymap *m, km_emit_fn emit, void *context) {
    struct km_config config;
    km_default_config(&config);
    km_init_config(m, &config, emit, context);
}

/* Every source owns one reference; emit only the first down and last up. */
static inline void km_press(struct keymap *m, int code) {
    if (m->refs[code]++ == 0) m->emit(m->context, code, 1);
}
static inline void km_release(struct keymap *m, int code) {
    if (m->refs[code] && --m->refs[code] == 0) m->emit(m->context, code, 0);
}
static inline void km_activate(struct keymap *m, unsigned i) {
    struct km_dual_state *d = &m->dual[i];
    if (!d->active) {
        d->active = 1;
        km_press(m, m->config.rules[i].modifier);
    }
}

static inline void km_tick(struct keymap *m, int64_t now) {
    for (unsigned i = 0; i < m->config.count; i++) {
        const struct km_rule *r = &m->config.rules[i];
        struct km_dual_state *d = &m->dual[i];
        if (r->type == KM_DUAL && m->down[r->source] && !d->active &&
            now - d->since >= KM_HOLD_MS) km_activate(m, i);
    }
}

/* Returns ms until a pending hold activation, or -1 if no timer is needed. */
static inline int km_wait_ms(const struct keymap *m, int64_t now) {
    int result = -1;
    for (unsigned i = 0; i < m->config.count; i++) {
        const struct km_rule *r = &m->config.rules[i];
        const struct km_dual_state *d = &m->dual[i];
        if (r->type == KM_DUAL && m->down[r->source] && !d->active) {
            int64_t elapsed = now - d->since;
            int remaining = elapsed >= KM_HOLD_MS ? 0 :
                            elapsed <= 0 ? KM_HOLD_MS : KM_HOLD_MS - (int)elapsed;
            if (result < 0 || remaining < result) result = remaining;
        }
    }
    return result;
}

static inline void km_key(struct keymap *m, int code, int value, int64_t now) {
    const struct km_rule *rule = NULL;
    unsigned index = 0;
    km_tick(m, now);
    if (code < 0 || code > KM_KEY_MAX || value < 0 || value > 2) return;
    for (unsigned i = 0; i < m->config.count; i++) {
        if (m->config.rules[i].source == code) {
            rule = &m->config.rules[i]; index = i; break;
        }
    }
    if (value == 1) {
        if (m->down[code]) return;
        /* A new physical press makes each already-down dual a chord. */
        for (unsigned i = 0; i < m->config.count; i++) {
            const struct km_rule *r = &m->config.rules[i];
            if (r->type == KM_DUAL && m->down[r->source] && r->source != code) {
                m->dual[i].used = 1;
                km_activate(m, i);
            }
        }
        m->down[code] = 1;
        if (rule && rule->type == KM_DUAL) {
            m->dual[index] = (struct km_dual_state){.since = now};
        } else {
            km_press(m, rule ? rule->tap : code);
        }
    } else if (value == 0) {
        if (!m->down[code]) return;
        m->down[code] = 0;
        if (rule && rule->type == KM_DUAL) {
            struct km_dual_state *d = &m->dual[index];
            int tap = !d->used && now - d->since < KM_TAP_MS;
            if (d->active) km_release(m, rule->modifier);
            *d = (struct km_dual_state){0};
            /* A tap cannot safely release an output owned by another source. */
            if (tap && !m->refs[rule->tap]) {
                km_press(m, rule->tap);
                km_release(m, rule->tap);
            }
        } else {
            km_release(m, rule ? rule->tap : code);
        }
    } else if (m->down[code] && (!rule || rule->type == KM_SINGLE)) {
        /* Repeats belong to their source and never acquire another reference. */
        m->emit(m->context, rule ? rule->tap : code, 2);
    }
}
#endif
