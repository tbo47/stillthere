package io.github.tbo47.stillthere.core.links

/**
 * Query parameters that only track where a visitor came from (`utm_source`, `fbclid`...) or who
 * the visitor is (`mc_eid`, `mkt_tok`: the reader of a newsletter). They are cut off a link
 * before it is stored, and before it is followed.
 *
 * The list combines
 * - https://github.com/mpchadwick/tracking-query-params-registry (`_data/params.csv`), without
 *   five names that are short enough to select the page on other sites: `pp`, `kb`, `cid`,
 *   `sid`, `adid`;
 * - Brave's `brave-lists/query-filter.json` in https://github.com/brave/adblock-lists: its rule
 *   for every site, and of its rules for single sites `igsh`, `igshid`, `si`, `ref_src` and
 *   `ref_url`, here for every site;
 * - the four names Brave removes everywhere but on pages for unsubscribing
 *   (`components/query_filter/browser/utils.cc` in brave-core): `ck_subscriber_id`, `h_sid`,
 *   `h_slt`, `mkt_tok`. No such page belongs on the map.
 *
 * All were last read on 2026-12-28. Names are compared exactly, capitals included; every name
 * that starts with `utm_` is removed as well, without being listed (see `Links.isTracking`).
 */
internal val TRACKING_PARAMS: Set<String> = setOf(
    "fbclid", "gclid", "gclsrc", "gPromoCode", "gQT", "dclid", "gbraid", "wbraid", "gad_source",
    "gad_campaignid", "srsltid", "twclid", "yclid", "utm_content", "utm_term", "utm_campaign",
    "utm_medium", "utm_source", "utm_id", "utm_source_platform", "utm_creative_format",
    "utm_marketing_tactic", "_ga", "_gl", "mc_cid", "mc_eid", "_bta_tid", "_bta_c",
    "trk_contact", "trk_msg", "trk_module", "trk_sid", "gdfms", "gdftrk", "gdffi", "_ke", "_kx",
    "redirect_log_mongo_id", "redirect_mongo_id", "sb_referer_host", "mkwid", "pcrid", "ef_id",
    "s_kwcid", "msclkid", "dm_i", "epik", "pk_campaign", "pk_kwd", "pk_keyword",
    "piwik_campaign", "piwik_kwd", "piwik_keyword", "mtm_campaign", "mtm_keyword", "mtm_source",
    "mtm_medium", "mtm_content", "mtm_cid", "mtm_group", "mtm_placement", "matomo_campaign",
    "matomo_keyword", "matomo_source", "matomo_medium", "matomo_content", "matomo_cid",
    "matomo_group", "matomo_placement", "hsa_cam", "hsa_grp", "hsa_mt", "hsa_src", "hsa_ad",
    "hsa_acc", "hsa_net", "hsa_kw", "hsa_tgt", "hsa_ver", "_branch_match_id", "mkevt", "mkcid",
    "mkrid", "campid", "toolid", "customid", "igshid", "si", "sms_source", "sms_click",
    "sms_uph", "ttclid", "ndclid", "ScCid", "rtid", "irclickid", "vmcid", "tw_source",
    "tw_campaign", "tw_term", "tw_content", "tw_adid", "klar_source", "klar_cpid", "klar_adid",
    "__hsfp", "__hssc", "__hstc", "__s", "_bhlid", "_branch_referrer", "_hsenc", "_openstat",
    "at_recipient_id", "at_recipient_list", "bbeml", "bsft_clkid", "bsft_uid", "et_rid",
    "fb_action_ids", "fb_comment_id", "guce_referrer", "guce_referrer_sig", "hsCtaTracking",
    "ml_subscriber", "ml_subscriber_hash", "oft_c", "oft_ck", "oft_d", "oft_id", "oft_ids",
    "oft_k", "oft_lk", "oft_sk", "oly_anon_id", "oly_enc_id", "pk_cid", "rb_clickid", "s_cid",
    "sc_customer", "sc_eh", "sc_uid", "ss_email_id", "unicorn_click_id", "vero_conv", "vero_id",
    "vgo_ee", "wickedid", "ymclid", "ysclid", "igsh", "pk_source", "pk_medium", "pk_content",
    "_hsmi", "tw_kwdid", "gadid", "fbadid", "ttadid", "scadid", "padid", "bg_kw", "bg_aid_k",
    "bg_aid_v", "bg_campaign", "bg_source", "bg_source_id", "cto_pld", "rtbhc", "nbt",
    "nb_adtype", "nb_ap", "nb_expid_meta", "nb_fii", "nb_klid", "nb_kwd", "nb_li_ms",
    "nb_lp_ms", "nb_mi", "nb_mt", "nb_pc", "nb_pi", "nb_placement", "nb_ppi", "nb_ti",
    "channable", "adgroupid", "adtype", "fbc_id", "h_ad_id", "meta_placement",
    "meta_site_source", "cq_cmp", "cq_con", "cq_med", "cq_net", "cq_plac", "cq_plt", "cq_src",
    "cq_term", "pl_gc", "sfmc_activityid", "sfmc_id", "syclid", "ref_src", "ref_url",
    "ck_subscriber_id", "h_sid", "h_slt", "mkt_tok",
)
