// Android port of MBoard Translation/EnglishTranslator.mm and MSpeech (MIT).
// Freococo MyanmarTranslator 210M Pro model definition, Apache-2.0.
#pragma once
#include "weights.hpp"
#include <sentencepiece_processor.h>
#include <array>
#include <functional>

namespace mboard {
constexpr int width = 768, head = 64, inner = 2816, layers = 8, vocab = 65664;
constexpr int burmese = 65536, english = 65537, bos = 1, eos = 2, maxInput = 128, maxOutput = 192;

struct Attention {
    Weight q, kv, out, qNorm, kNorm;
    Floats keys, values;
};

struct Layer {
    Attention self, cross;
    Weight norm1, norm2, norm3, gateUp, down;

    void load(Weights &w, const std::string &prefix, bool decoder) {
        auto get = [&](const char *suffix, int rows, int cols = 0) {
            return w.get(prefix + suffix, rows, cols);
        };
        norm1 = get("norm1", width);
        norm2 = get("norm2", width);
        gateUp = get("mlp.gate_up", 2 * inner, width);
        down = get("mlp.down", width, inner);
        self.q = get("self_attn.qkv", 3 * width, width);
        self.kv = self.q + width * width;
        self.out = get("self_attn.out", width, width);
        self.qNorm = get("self_attn.q_norm", head);
        self.kNorm = get("self_attn.k_norm", head);
        if (decoder) {
            norm3 = get("norm3", width);
            cross.q = get("cross_attn.q_proj", width, width);
            cross.kv = get("cross_attn.kv_proj", 2 * width, width);
            cross.out = get("cross_attn.out", width, width);
            cross.qNorm = get("cross_attn.q_norm", head);
            cross.kNorm = get("cross_attn.k_norm", head);
        }
    }
};

void normalize(float *x, Weight weight, int n) {
    float sum = dot(x, x, n);
    float scale = 1.f / std::sqrt(sum / n + 1e-6f);
    float factors[width];
    expand(weight, factors, n);
    for (int i = 0; i < n; ++i) x[i] *= scale * factors[i];
}

Floats normalized(Floats x, Weight w) {
    for (size_t i = 0; i < x.size(); i += width) normalize(x.data() + i, w, width);
    return x;
}

void prepareHeads(Floats &x, Weight norm, int position, bool rotary) {
    for (size_t i = 0; i < x.size(); i += head) {
        float *p = x.data() + i;
        normalize(p, norm, head);
        if (!rotary) continue;
        // Q and K use the same permutation, so interleaving the rotated pairs
        // preserves their dot product.
        for (int j = 0; j < head; j += 2) {
            float angle = (position + i / width) * std::pow(10000.f, -float(j) / head);
            float c = std::cos(angle), s = std::sin(angle), a = p[j], b = p[j+1];
            p[j] = a*c - b*s;
            p[j+1] = a*s + b*c;
        }
    }
}

struct Network {
    Weights weights;
    Weight embedding, encNorm, decNorm;
    std::array<Layer, layers> encoder, decoder;
    sentencepiece::SentencePieceProcessor tokenizer;
    explicit Network(const std::string &directory)
        : weights(directory + "/model.safetensors") {
        embedding = weights.get("embed_tokens", vocab, width);
        encNorm = weights.get("enc_norm", width);
        decNorm = weights.get("dec_norm", width);
        for (int i = 0; i < layers; ++i) {
            encoder[i].load(weights, "encoder." + std::to_string(i) + ".", false);
            decoder[i].load(weights, "decoder." + std::to_string(i) + ".", true);
        }
        require(tokenizer.Load(directory + "/tokenizer.model").ok()
                && tokenizer.GetPieceSize() == 65536 && tokenizer.bos_id() == bos && tokenizer.eos_id() == eos);
    }

    Floats project(const Floats &x, Weight w, int out, int in = width) {
        require(in > 0 && in % 8 == 0 && x.size() % in == 0);
        const int rows = int(x.size()) / in;
        Floats y(rows * out);
        int i = 0;
        for (; i + 4 <= rows; i += 4)
            projectBlock<4>(x.data() + i * in, w, y.data() + i * out, out, in);
        for (; i < rows; ++i)
            projectBlock<1>(x.data() + i * in, w, y.data() + i * out, out, in);
        return y;
    }

    Floats embed(const std::vector<int> &ids) {
        Floats x(ids.size() * width);
        for (size_t i = 0; i < ids.size(); ++i) {
            require(ids[i] >= 0 && ids[i] < vocab);
            expand(embedding + ids[i] * width, x.data() + i * width, width);
        }
        for (auto &v : x) v *= std::sqrt(float(width));
        return x;
    }

    void addKeys(Attention &attention, const Floats &x, bool rotary) {
        auto keys = project(x, attention.kv, width);
        auto values = project(x, attention.kv + width * width, width);
        prepareHeads(keys, attention.kNorm, int(attention.keys.size()) / width, rotary);
        // Encoder and cross-attention project the whole sequence once. Transfer
        // ownership instead of duplicating both buffers at the allocation peak.
        if (attention.keys.capacity() == 0) {
            attention.keys = std::move(keys);
            attention.values = std::move(values);
        } else {
            attention.keys.insert(attention.keys.end(), keys.begin(), keys.end());
            attention.values.insert(attention.values.end(), values.begin(), values.end());
        }
    }

    void attend(Floats &state, Weight norm, Attention &attention, bool self) {
        auto x = normalized(state, norm);
        auto q = project(x, attention.q, width);
        prepareHeads(q, attention.qNorm, int(attention.keys.size()) / width, self);
        if (self) addKeys(attention, x, true);
        int length = int(attention.keys.size()) / width;
        Floats scores(length), context(q.size());
        for (size_t i = 0; i < q.size(); i += head) {
            int h = i % width;
            for (int t = 0; t < length; ++t)
                scores[t] = dot(attention.keys.data() + t * width + h, q.data() + i, head) * .125f;
            float highest = *std::max_element(scores.begin(), scores.end()), sum = 0;
            for (float &v : scores) { v = std::exp(v - highest); sum += v; }
            for (int t = 0; t < length; ++t) {
                const float *v = attention.values.data() + t * width + h;
                const float attentionWeight = scores[t] / sum;
                for (int j = 0; j < head; ++j) context[i + j] += attentionWeight * v[j];
            }
        }
        auto delta = project(context, attention.out, width);
        for (size_t i = 0; i < state.size(); ++i) state[i] += delta[i];
    }

    void feedForward(Floats &state, Weight norm, Layer &layer) {
        auto x = normalized(state, norm);
        auto gate = project(x, layer.gateUp, inner);
        auto up = project(x, layer.gateUp + width * inner, inner);
        for (size_t i = 0; i < gate.size(); ++i) gate[i] *= up[i] / (1.f + std::exp(-gate[i]));
        auto delta = project(gate, layer.down, width, inner);
        for (size_t i = 0; i < state.size(); ++i) state[i] += delta[i];
    }

    std::vector<int> encode(const std::string &text) {
        std::vector<int> ids;
        require(text.size() <= 32768 && text.find('\0') == std::string::npos);
        require(tokenizer.Encode(text, &ids).ok());
        return ids;
    }

    std::string translate(const std::string &text, int target, const std::function<bool()> &cancelled) {
        require(target == english || target == burmese);
        auto ids = encode(text);
        if (ids.empty() || ids.size() > maxInput)
            throw std::runtime_error("Choose a shorter passage.");
        // Reuse the tokenizer and mapped weights, never the previous sentence's
        // attention buffers. Release them before allocating encoder scratch.
        for (auto &layer : decoder) {
            Floats().swap(layer.self.keys);
            Floats().swap(layer.self.values);
            Floats().swap(layer.cross.keys);
            Floats().swap(layer.cross.values);
        }
        ids.insert(ids.begin(), target);
        ids.push_back(eos);
        if (cancelled()) return {};
        auto source = embed(ids);
        for (auto &layer : encoder) {
            if (cancelled()) return {};
            layer.self.keys.clear();
            layer.self.values.clear();
            attend(source, layer.norm1, layer.self, true);
            Floats().swap(layer.self.keys);
            Floats().swap(layer.self.values);
            feedForward(source, layer.norm2, layer);
        }
        source = normalized(std::move(source), encNorm);
        for (auto &layer : decoder) {
            if (cancelled()) return {};
            addKeys(layer.cross, source, false);
            layer.self.keys.reserve(maxOutput * width);
            layer.self.values.reserve(maxOutput * width);
        }
        Floats().swap(source);
        std::vector<int> result;
        std::vector<bool> seen(65536);
        int current = bos;
        for (int step = 0; step < maxOutput; ++step) {
            auto x = embed({current});
            for (auto &layer : decoder) {
                if (cancelled()) return {};
                attend(x, layer.norm1, layer.self, true);
                attend(x, layer.norm2, layer.cross, false);
                feedForward(x, layer.norm3, layer);
            }
            auto logits = project(normalized(std::move(x), decNorm), embedding, 65536);
            current = eos;
            for (int token = 4; token < 65536; ++token) {
                if (seen[token]) logits[token] *= logits[token] > 0 ? 1.f / 1.12f : 1.12f;
                if (logits[token] > logits[current]) current = token;
            }
            if (current == eos) {
                std::string output;
                require(tokenizer.Decode(result, &output).ok());
                require(!output.empty() && output.size() <= 32768);
                return output;
            }
            result.push_back(current);
            seen[current] = true;
        }
        throw std::runtime_error("Translation did not finish. Try a shorter transcript.");
    }
};
}  // namespace mboard
