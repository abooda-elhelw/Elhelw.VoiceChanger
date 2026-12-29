package com.elhelw.voicechanger.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.elhelw.voicechanger.Progress
import micmask.core.FaissIvfIndex
import micmask.core.Resampler
import micmask.core.RvcFilePipeline
import java.io.File

/** Thin Java-friendly wrapper around the RVC file pipeline. */
class RvcEngine {

    private var env: OrtEnvironment? = null
    private var hubert: OrtSession? = null
    private var rmvpe: OrtSession? = null
    private var synth: OrtSession? = null
    private var pipe: RvcFilePipeline? = null
    private var indexRate = 0f

    var modelName: String = ""
        private set

    fun load(hubertPath: String, rmvpePath: String, modelPath: String, threads: Int): String =
        load(hubertPath, rmvpePath, modelPath, "", threads)

    fun load(hubertPath: String, rmvpePath: String, modelPath: String, indexPath: String?, threads: Int): String {
        release()
        for (p in arrayOf(hubertPath, rmvpePath, modelPath)) {
            if (!File(p).isFile) return "ملف ناقص: " + File(p).name
        }
        return try {
            val e = OrtEnvironment.getEnvironment()
            val o = OrtSession.SessionOptions()
            o.setIntraOpNumThreads(if (threads < 1) 2 else threads)
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            val h = e.createSession(hubertPath, o)
            val r = e.createSession(rmvpePath, o)
            val s = e.createSession(modelPath, o)
            var idx: FaissIvfIndex? = null
            if (indexPath != null && indexPath.isNotEmpty()) {
                val f = File(indexPath)
                if (f.isFile) idx = try {
                    FaissIvfIndex.load(f, null)
                } catch (t: Throwable) {
                    null
                }
            }
            indexRate = if (idx != null) 0.6f else 0f
            env = e
            hubert = h
            rmvpe = r
            synth = s
            modelName = File(modelPath).name

            if (!h.inputInfo.keys.contains("source")) {
                release()
                return "الأساسيات غلط — HuBERT مش الملف المتوقع"
            }
            if (!r.inputInfo.keys.contains("input")) {
                release()
                return "الأساسيات غلط — RMVPE مش الملف المتوقع"
            }
            val si = s.inputInfo.keys
            val so = s.outputInfo.keys
            if (!(si.contains("phone") && si.contains("pitch") && si.contains("pitchf") && so.contains("audio"))) {
                release()
                return "الملف ده مش موديل صوت RVC — مدخلاته: " + si.joinToString("، ")
            }
            pipe = RvcFilePipeline(e, h, r, s, idx)
            "ok"
        } catch (t: Throwable) {
            release()
            "الموديل مش متوافق: " + (t.message ?: t.javaClass.simpleName)
        }
    }

    fun ready(): Boolean = pipe != null

    fun to16k(samples: FloatArray, sampleRate: Int): FloatArray =
        if (sampleRate == 16000) samples else Resampler.convert(samples, sampleRate, 16000)

    /** x16 must be 16 kHz mono. Returns 48 kHz mono. */
    fun convert(x16: FloatArray, pitch: Float, protect: Float, cb: Progress?): FloatArray {
        val p = pipe ?: throw IllegalStateException("مفيش موديل محمّل")
        return p.convert(x16, RvcFilePipeline.Params(pitch, indexRate, protect)) { stage, pr ->
            cb?.on(stage, pr)
        }
    }

    fun release() {
        try {
            hubert?.close()
        } catch (t: Throwable) {
        }
        try {
            rmvpe?.close()
        } catch (t: Throwable) {
        }
        try {
            synth?.close()
        } catch (t: Throwable) {
        }
        hubert = null
        rmvpe = null
        synth = null
        pipe = null
        indexRate = 0f
    }
}
