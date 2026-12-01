#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "mapping.h"

struct event { int code, value; };
struct trace { struct event events[1024]; int count; };
static void emit(void *ctx, int code, int value) {
    struct trace *t = ctx;
    if (t->count >= (int)(sizeof(t->events) / sizeof(t->events[0]))) abort();
    t->events[t->count++] = (struct event){code, value};
}
#define E(code,value) {code,value}
#define CHECK(...) do { \
    const struct event want[] = {__VA_ARGS__}; \
    int n = (int)(sizeof(want)/sizeof(want[0])); \
    if (t.count != n) { fprintf(stderr,"line %d: got %d events, expected %d\n",__LINE__,t.count,n); exit(1); } \
    for (int i=0;i<n;i++) if (t.events[i].code != want[i].code || t.events[i].value != want[i].value) { \
        fprintf(stderr,"line %d event %d: got %d:%d, expected %d:%d\n",__LINE__,i,t.events[i].code,t.events[i].value,want[i].code,want[i].value); exit(1); \
    } \
} while (0)
#define REQUIRE(expr) do { if (!(expr)) { fprintf(stderr, "line %d: %s\n", __LINE__, #expr); exit(1); } } while (0)
#define EMPTY() REQUIRE(t.count == 0)
#define RESET() do { t=(struct trace){0}; km_init(&m,emit,&t); } while (0)
#define CONFIG(text) do { \
    const char *err = NULL; \
    REQUIRE(km_parse_config(&config, (text), &err) == 0); \
    REQUIRE(err == NULL); \
    t=(struct trace){0}; km_init_config(&m,&config,emit,&t); \
} while (0)

static void test_defaults(void) {
    struct keymap m; struct trace t;
    RESET(); km_key(&m,KM_CAPS,1,0); km_key(&m,KM_CAPS,0,10);
    CHECK(E(KM_ESC,1),E(KM_ESC,0));
    RESET(); km_key(&m,KM_CAPS,1,0); km_tick(&m,20); km_key(&m,KM_CAPS,0,50);
    CHECK(E(KM_CTRL,1),E(KM_CTRL,0),E(KM_ESC,1),E(KM_ESC,0));
    RESET(); km_key(&m,KM_CAPS,1,0); km_tick(&m,20); km_key(&m,KM_CAPS,0,400);
    CHECK(E(KM_CTRL,1),E(KM_CTRL,0));
    RESET(); km_key(&m,KM_CAPS,1,0); km_key(&m,46,1,5); km_key(&m,46,0,15); km_key(&m,KM_CAPS,0,16);
    CHECK(E(KM_CTRL,1),E(46,1),E(46,0),E(KM_CTRL,0));
    RESET(); km_key(&m,KM_TAB,1,0); km_key(&m,35,1,5); km_key(&m,35,0,15); km_key(&m,KM_TAB,0,16);
    CHECK(E(KM_ALT,1),E(35,1),E(35,0),E(KM_ALT,0));
    RESET(); km_key(&m,KM_TAB,1,0); km_key(&m,KM_TAB,0,10);
    CHECK(E(KM_TAB,1),E(KM_TAB,0));
    RESET(); km_key(&m,KM_ESC,1,0); km_key(&m,KM_ESC,0,10);
    CHECK(E(KM_CAPS,1),E(KM_CAPS,0));
    RESET(); km_key(&m,KM_CTRL,1,0); km_key(&m,KM_CAPS,1,1); km_tick(&m,25); km_key(&m,KM_CTRL,0,30); km_key(&m,46,1,35); km_key(&m,46,0,36); km_key(&m,KM_CAPS,0,40);
    CHECK(E(KM_CTRL,1),E(46,1),E(46,0),E(KM_CTRL,0));
    RESET(); km_key(&m,KM_CAPS,1,0); km_key(&m,KM_TAB,1,5); km_key(&m,KM_TAB,0,10); km_key(&m,KM_CAPS,0,11);
    CHECK(E(KM_CTRL,1),E(KM_TAB,1),E(KM_TAB,0),E(KM_CTRL,0));
    RESET(); km_key(&m,KM_ALT,1,0); km_key(&m,KM_TAB,1,1); km_tick(&m,25); km_key(&m,35,1,30); km_key(&m,35,2,31); km_key(&m,35,0,32); km_key(&m,KM_TAB,0,33); km_key(&m,KM_ALT,0,34);
    CHECK(E(KM_ALT,1),E(35,1),E(35,2),E(35,0),E(KM_ALT,0));
}

static void test_parser(void) {
    const char *invalid[] = {
        "", "v", "v2", "v1 ", " v1", "v1;", "v1;;1,s,2", "v1;1,s,2;",
        "v1;1,s", "v1;1,s,", "v1;1,s,2,3", "v1;1,d,2", "v1;1,d,2,",
        "v1;1,d,2,29,30", "v1;1,x,2", "v1;1,S,2", "v1;1, s,2", "v1;1,s,2\n",
        "v1;0,s,2", "v1;1,s,0", "v1;768,s,2", "v1;1,s,768", "v1;1,d,2,768",
        "v1;-1,s,2", "v1;+1,s,2", "v1;1,s,-2", "v1;1.0,s,2", "v1;1,s,2.0",
        "v1;1,d,2,1", "v1;1,d,2,28", "v1;1,d,2,0", "v1;1,s,2;1,d,3,29",
        "v1;01,s,2;1,s,3", "v1;9999999999999999999999999999999999999,s,2",
        "v1;1,s,9999999999999999999999999999999", "v1;1,s,2\xC2\xA0", "v1\xEF\xBC\x9B\x31,s,2"
    };
    struct km_config config, saved;
    const char *error;
    km_default_config(&config);
    memcpy(&saved, &config, sizeof(saved));
    for (unsigned i = 0; i < sizeof(invalid)/sizeof(invalid[0]); i++) {
        error = NULL;
        if (km_parse_config(&config, invalid[i], &error) == 0 || !error ||
            memcmp(&config, &saved, sizeof(config)) != 0) {
            fprintf(stderr, "invalid config accepted or changed output: %s\n", invalid[i]); exit(1);
        }
    }
    error = NULL;
    REQUIRE(km_parse_config(&config, NULL, &error) < 0 && error);
    REQUIRE(km_parse_config(&config, "v1", &error) == 0 && config.count == 0 && !error);
    REQUIRE(km_parse_config(&config, "v1;58,d,1,29;1,s,58;15,d,15,56", &error) == 0 && config.count == 3);
    REQUIRE(config.rules[0].source == 58 && config.rules[0].tap == 1 && config.rules[0].modifier == 29 && config.rules[0].type == KM_DUAL);
    REQUIRE(config.rules[1].source == 1 && config.rules[1].tap == 58 && config.rules[1].type == KM_SINGLE);
    REQUIRE(km_parse_config(&config, "v1;00767,s,0001", &error) == 0 && config.rules[0].source == 767 && config.rules[0].tap == 1);
    const int modifiers[] = {29,97,42,54,56,100,125,126};
    for (unsigned i = 0; i < sizeof(modifiers)/sizeof(modifiers[0]); i++) {
        char text[40];
        snprintf(text, sizeof(text), "v1;1,d,767,%d", modifiers[i]);
        REQUIRE(km_parse_config(&config, text, &error) == 0 && config.rules[0].modifier == modifiers[i]);
    }
    char text[1200] = "v1";
    size_t used = strlen(text);
    for (int i = 1; i <= 65; i++) {
        int n = snprintf(text + used, sizeof(text) - used, ";%d,s,767", i);
        REQUIRE(n > 0 && (size_t)n < sizeof(text) - used);
        used += (size_t)n;
        if (i == 64) REQUIRE(km_parse_config(&config, text, &error) == 0 && config.count == 64);
    }
    memcpy(&saved, &config, sizeof(saved));
    REQUIRE(km_parse_config(&config, text, &error) < 0 && error && strstr(error, "64"));
    REQUIRE(memcmp(&config, &saved, sizeof(config)) == 0);
}

static void test_options(void) {
    struct km_options options, saved;
    const char *error;
    char *defaults[] = {"s8-keymap"};
    char *empty[] = {"s8-keymap", "--map-config", "v1"};
    char *name[] = {"s8-keymap", "--test-name", "keyboard"};
    char *first[] = {"s8-keymap", "--map-config", "v1;1,s,767", "--test-name", "keyboard"};
    char *second[] = {"s8-keymap", "--test-name", "keyboard", "--map-config", "v1;1,s,767"};
    char *bad[][8] = {
        {"s8-keymap", "--map-config", NULL},
        {"s8-keymap", "--test-name", NULL},
        {"s8-keymap", "--map-config", "", NULL},
        {"s8-keymap", "--test-name", "", NULL},
        {"s8-keymap", "--unknown", "x", NULL},
        {"s8-keymap", "extra", NULL},
        {"s8-keymap", "--map-config=v1", NULL},
        {"s8-keymap", "--map-config", "--test-name", "keyboard", NULL},
        {"s8-keymap", "--test-name", "--map-config", "v1", NULL},
        {"s8-keymap", "--map-config", "v1", "--map-config", "v1", NULL},
        {"s8-keymap", "--test-name", "one", "--test-name", "two", NULL},
        {"s8-keymap", "--map-config", "v1;1,s,768", NULL},
        {"s8-keymap", "--test-name", "keyboard", "--map-config", "v1;1,s,2;1,s,3", NULL}
    };
    REQUIRE(km_parse_options(&options, 1, defaults, &error) == 0 && !error &&
            !options.test_name && options.config.count == 3);
    REQUIRE(km_parse_options(&options, 3, empty, &error) == 0 && !options.test_name && options.config.count == 0);
    REQUIRE(km_parse_options(&options, 3, name, &error) == 0 &&
            !strcmp(options.test_name, "keyboard") && options.config.count == 3);
    REQUIRE(km_parse_options(&options, 5, first, &error) == 0 &&
            !strcmp(options.test_name, "keyboard") && options.config.count == 1 && options.config.rules[0].tap == 767);
    REQUIRE(km_parse_options(&options, 5, second, &error) == 0 &&
            !strcmp(options.test_name, "keyboard") && options.config.count == 1 && options.config.rules[0].tap == 767);
    memcpy(&saved, &options, sizeof(saved));
    for (unsigned i = 0; i < sizeof(bad)/sizeof(bad[0]); i++) {
        int argc = 0;
        while (bad[i][argc]) argc++;
        error = NULL;
        REQUIRE(km_parse_options(&options, argc, bad[i], &error) < 0 && error);
        REQUIRE(memcmp(&options, &saved, sizeof(options)) == 0);
    }
}

static void test_custom_and_empty(void) {
    struct keymap m; struct trace t; struct km_config config;
    CONFIG("v1");
    km_key(&m,58,1,0); km_key(&m,58,2,1); km_key(&m,58,0,2);
    km_key(&m,1,1,3); km_key(&m,1,0,4); km_key(&m,15,1,5); km_key(&m,15,0,6);
    CHECK(E(58,1),E(58,2),E(58,0),E(1,1),E(1,0),E(15,1),E(15,0));
    CONFIG("v1;1,s,58;58,s,42;15,d,767,97");
    km_key(&m,1,1,0); km_key(&m,1,2,1); km_key(&m,1,0,2);
    km_key(&m,58,1,3); km_key(&m,58,0,4); km_key(&m,100,1,5); km_key(&m,100,0,6);
    CHECK(E(58,1),E(58,2),E(58,0),E(42,1),E(42,0),E(100,1),E(100,0));
    CONFIG("v1;15,d,767,97");
    km_key(&m,15,1,0); km_key(&m,15,2,1); km_key(&m,15,0,10);
    CHECK(E(767,1),E(767,0));
    CONFIG("v1;15,d,767,97");
    km_key(&m,15,1,0); km_key(&m,46,1,1); km_key(&m,46,2,2); km_key(&m,46,0,3); km_key(&m,15,0,4);
    CHECK(E(97,1),E(46,1),E(46,2),E(46,0),E(97,0));
}

static void test_overlaps(void) {
    struct keymap m; struct trace t; struct km_config config;
    /* Two single mappings and the physical output share one reference count. */
    CONFIG("v1;1,s,42;2,s,42");
    km_key(&m,1,1,0); km_key(&m,42,1,1); km_key(&m,2,1,2);
    km_key(&m,1,2,3); km_key(&m,1,0,4); km_key(&m,42,0,5);
    km_key(&m,2,2,6); km_key(&m,2,0,7);
    CHECK(E(42,1),E(42,2),E(42,2),E(42,0));
    CONFIG("v1;1,s,42;2,s,42");
    km_key(&m,42,1,0); km_key(&m,1,1,1); km_key(&m,2,1,2);
    km_key(&m,2,0,3); km_key(&m,1,0,4); km_key(&m,42,0,5);
    CHECK(E(42,1),E(42,0));
    /* Different dual-role sources can hold the same modifier simultaneously. */
    CONFIG("v1;58,d,1,97;15,d,15,97");
    km_key(&m,58,1,0); km_key(&m,15,1,5); km_tick(&m,25);
    km_key(&m,46,1,26); km_key(&m,58,0,27); km_key(&m,46,0,28); km_key(&m,15,0,29);
    CHECK(E(97,1),E(46,1),E(46,0),E(97,0));
    CONFIG("v1;58,d,1,97;15,d,15,97");
    km_key(&m,97,1,0); km_key(&m,58,1,1); km_key(&m,15,1,2); km_tick(&m,22);
    km_key(&m,97,0,23); km_key(&m,46,1,24); km_key(&m,15,0,25); km_key(&m,58,0,26); km_key(&m,46,0,27);
    CHECK(E(97,1),E(46,1),E(97,0),E(46,0));
    /* A held tap target is never released or repeated by a different tap. */
    CONFIG("v1;58,d,42,29");
    km_key(&m,42,1,0); km_key(&m,58,1,1); km_key(&m,58,0,2); km_key(&m,42,0,3);
    CHECK(E(42,1),E(42,0));
    CONFIG("v1;58,d,29,29");
    km_key(&m,29,1,0); km_key(&m,58,1,1); km_tick(&m,21); km_key(&m,58,0,22); km_key(&m,29,0,23);
    CHECK(E(29,1),E(29,0));
    /* A physical modifier may itself be remapped; its raw press is not an output. */
    CONFIG("v1;29,s,42;58,d,1,29");
    km_key(&m,29,1,0); km_key(&m,58,1,1); km_key(&m,46,1,2); km_key(&m,29,0,3); km_key(&m,46,0,4); km_key(&m,58,0,5);
    CHECK(E(42,1),E(29,1),E(46,1),E(42,0),E(46,0),E(29,0));
}

static void test_all_modifiers(void) {
    const int modifiers[] = {29,97,42,54,56,100,125,126};
    struct keymap m; struct trace t; struct km_config config;
    for (unsigned i = 0; i < sizeof(modifiers)/sizeof(modifiers[0]); i++) {
        char text[40];
        int mod = modifiers[i];
        snprintf(text, sizeof(text), "v1;58,d,1,%d", mod);
        CONFIG(text);
        km_key(&m,mod,1,0); km_key(&m,58,1,1); km_tick(&m,21);
        km_key(&m,mod,0,22); km_key(&m,46,1,23); km_key(&m,46,0,24); km_key(&m,58,0,25);
        CHECK(E(mod,1),E(46,1),E(46,0),E(mod,0));
    }
}

static void test_timing_and_repeats(void) {
    struct keymap m; struct trace t; struct km_config config;
    RESET(); km_key(&m,58,1,100);
    REQUIRE(km_wait_ms(&m,100)==20 && km_wait_ms(&m,105)==15 && km_wait_ms(&m,119)==1 && km_wait_ms(&m,120)==0);
    km_tick(&m,119); EMPTY(); km_tick(&m,120); REQUIRE(km_wait_ms(&m,120)==-1);
    km_key(&m,58,0,399); CHECK(E(29,1),E(29,0),E(1,1),E(1,0));
    RESET(); km_key(&m,58,1,100); km_key(&m,58,0,119); CHECK(E(1,1),E(1,0));
    RESET(); km_key(&m,58,1,100); km_key(&m,58,0,120); CHECK(E(29,1),E(29,0),E(1,1),E(1,0));
    RESET(); km_key(&m,58,1,100); km_key(&m,58,0,400); CHECK(E(29,1),E(29,0));
    RESET(); km_key(&m,58,1,100); km_key(&m,46,1,101); km_key(&m,46,0,102); km_key(&m,58,0,103);
    CHECK(E(29,1),E(46,1),E(46,0),E(29,0));
    CONFIG("v1;58,d,1,29;15,d,15,56");
    km_key(&m,58,1,0); km_key(&m,15,1,5); REQUIRE(km_wait_ms(&m,10)==15);
    km_tick(&m,24); CHECK(E(29,1)); km_tick(&m,25); CHECK(E(29,1),E(56,1));
    km_key(&m,58,0,26); km_key(&m,15,0,300);
    CHECK(E(29,1),E(56,1),E(29,0),E(56,0),E(15,1),E(15,0));
    /* Orphan repeats/releases and duplicate downs cannot create references. */
    CONFIG("v1;1,s,42;58,d,1,29");
    km_key(&m,1,2,0); km_key(&m,1,0,1); km_key(&m,1,1,2); km_key(&m,1,1,3);
    km_key(&m,1,2,4); km_key(&m,1,0,5); km_key(&m,1,0,6); km_key(&m,1,2,7);
    km_key(&m,58,1,8); km_key(&m,58,2,9); km_key(&m,58,1,10); km_key(&m,58,0,11); km_key(&m,58,2,12);
    CHECK(E(42,1),E(42,2),E(42,0),E(1,1),E(1,0));
}

/* Exercise many overlapping sources, repeats and duals with deterministic input. */
struct invariant_trace { unsigned char down[KM_KEY_COUNT]; };
static void invariant_emit(void *ctx, int code, int value) {
    struct invariant_trace *t = ctx;
    REQUIRE(code >= 0 && code < KM_KEY_COUNT);
    if (value == 1) { REQUIRE(!t->down[code]); t->down[code] = 1; }
    else if (value == 0) { REQUIRE(t->down[code]); t->down[code] = 0; }
    else { REQUIRE(value == 2 && t->down[code]); }
}
static void test_state_invariants(void) {
    const int codes[] = {1,2,3,15,29,42,46,54,56,58,97,100,125,126,300,767};
    struct km_config config;
    struct keymap m;
    struct invariant_trace t = {{0}};
    const char *error;
    REQUIRE(km_parse_config(&config,
        "v1;1,s,42;2,s,42;3,s,29;15,d,42,29;58,d,1,29;"
        "46,d,29,56;300,d,767,56;29,s,97", &error) == 0);
    km_init_config(&m, &config, invariant_emit, &t);
    unsigned seed = 123456789u;
    int64_t now = 0;
    for (int i = 0; i < 50000; i++) {
        seed = seed * 1664525u + 1013904223u;
        int code = codes[(seed >> 16) % (sizeof(codes)/sizeof(codes[0]))];
        seed = seed * 1664525u + 1013904223u;
        int value = (int)((seed >> 16) % 3);
        now += (seed >> 24) % 5;
        km_key(&m, code, value, now);
        if (i % 7 == 0) km_tick(&m, now);
    }
    for (unsigned i = 0; i < sizeof(codes)/sizeof(codes[0]); i++)
        km_key(&m, codes[i], 0, ++now);
    for (int i = 0; i < KM_KEY_COUNT; i++) {
        REQUIRE(!t.down[i]);
        REQUIRE(!m.refs[i]);
        REQUIRE(!m.down[i]);
    }
    REQUIRE(km_wait_ms(&m, now) == -1);
}

static void test_capabilities(void) {
    struct km_config config;
    const char *error;
    unsigned char keys[KM_KEY_COUNT / 8] = {0};
    /* Model a source keyboard with only codes 1 and 15. */
    keys[1/8] |= 1u << (1%8); keys[15/8] |= 1u << (15%8);
    REQUIRE(km_parse_config(&config, "v1;1,s,767;15,d,300,126", &error) == 0);
    km_add_output_capabilities(&config, keys);
    REQUIRE(keys[1/8] & (1u << (1%8)));
    REQUIRE(keys[15/8] & (1u << (15%8)));
    REQUIRE(keys[767/8] & (1u << (767%8)));
    REQUIRE(keys[300/8] & (1u << (300%8)));
    REQUIRE(keys[126/8] & (1u << (126%8)));
    REQUIRE(!(keys[42/8] & (1u << (42%8))));
    memset(keys, 0, sizeof(keys));
    REQUIRE(km_parse_config(&config, "v1", &error) == 0);
    km_add_output_capabilities(&config, keys);
    for (unsigned i = 0; i < sizeof(keys); i++) REQUIRE(keys[i] == 0);
    km_default_config(&config);
    km_add_output_capabilities(&config, keys);
    const int defaults[] = {KM_ESC,KM_TAB,KM_CTRL,KM_ALT,KM_CAPS};
    for (unsigned i = 0; i < sizeof(defaults)/sizeof(defaults[0]); i++)
        REQUIRE(keys[defaults[i]/8] & (1u << (defaults[i]%8)));
}

int main(void) {
    test_defaults(); test_parser(); test_options(); test_custom_and_empty(); test_overlaps();
    test_all_modifiers(); test_timing_and_repeats(); test_capabilities(); test_state_invariants();
    puts("mapping tests passed");
    return 0;
}
