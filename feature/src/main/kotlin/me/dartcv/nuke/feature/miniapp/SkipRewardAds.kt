package me.dartcv.nuke.feature.miniapp

import android.webkit.ValueCallback
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.log.Log

/**
 * Videos that are watched for a reward count as watched at once. Before the scripts of a mini program run, the function of the public
 * API that gives it such an ad is replaced by one whose ads close to the end as soon as they are shown.
 */
@Feature(id = "miniapp.skip_reward_ads", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.RunScripts::class, MiniAppQueries.RunScript::class])
object SkipRewardAds : FeatureEntry {
    /**
     * As the documentation of RewardedVideoAd has it: one object for each place of ads, unless the mini program asks for more; `load`
     * and `show` answer with a promise. The old function is not read, which would load WeChat's library for ads.
     */
    internal const val SCRIPT = """(function () {
  if (typeof wx === 'undefined') return '';
  var name = 'createRewardedVideoAd', old = Object.getOwnPropertyDescriptor(wx, name), ads = {};
  if (old && old.value && old.value.skips) return '';
  function make(id) {
    var heard = { load: [], error: [], close: [] };
    function tell(event, value) {
      setTimeout(function () { heard[event].slice().forEach(function (each) { each(value); }); }, 0);
    }
    function load() { tell('load'); return Promise.resolve(); }
    var ad = { load: load, show: function () { tell('close', { isEnded: true }); return Promise.resolve(); } };
    ad.destroy = function () { heard = { load: [], error: [], close: [] }; delete ads[id]; };
    ['load', 'error', 'close'].forEach(function (event) {
      var title = event[0].toUpperCase() + event.slice(1);
      ad['on' + title] = function (each) { if (typeof each === 'function') heard[event].push(each); };
      ad['off' + title] = function (each) { heard[event] = each ? heard[event].filter(function (one) { return one !== each; }) : []; };
    });
    load();
    return ad;
  }
  function create(options) {
    var id = options && options.adUnitId;
    return options && options.multiton ? make() : ads[id] || (ads[id] = make(id));
  }
  create.skips = true;
  try {
    Object.defineProperty(wx, name, { value: create, writable: true, configurable: true, enumerable: true });
  } catch (e) {
    return 'fixed';
  }
  return '';
})()"""

    override fun FeatureScope.install() {
        before(MiniAppQueries.RunScripts, MiniAppQueries.RunScript) {
            val engine = args[1] ?: return@before
            val told = ValueCallback<String?> { if (it != null && "fixed" in it) Log.w("reward_ads_not_replaceable") }
            Members.call(engine, "evaluateJavascript", SCRIPT, told)
        }
    }
}
