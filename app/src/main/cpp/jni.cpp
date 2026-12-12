#include <jni.h>
#include <algorithm>
#include <string>
#include <vector>
#include "llama.h"
static llama_model* model = nullptr;
static std::string str(JNIEnv* e, jbyteArray a) {
  std::string s(e->GetArrayLength(a), 0);
  e->GetByteArrayRegion(a, 0, s.size(), (jbyte*)&s[0]); return s;
}
static jbyteArray bytes(JNIEnv* e, const std::string& s) {
  jbyteArray a = e->NewByteArray(s.size());
  e->SetByteArrayRegion(a, 0, s.size(), (const jbyte*)s.data()); return a;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_oguripet_Llm_load(JNIEnv* e, jobject, jbyteArray path) {
  if (model) llama_model_free(model);
  llama_backend_init();
  auto p = llama_model_default_params(); p.n_gpu_layers = 0;
  model = llama_model_load_from_file(str(e, path).c_str(), p);
  return model != nullptr;
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_oguripet_Llm_info(JNIEnv* e, jobject) {
  if (!model) return bytes(e, "-");
  char d[128] = {0}; llama_model_desc(model, d, sizeof d);
  return bytes(e, std::string(d) + " | " + std::to_string(llama_model_n_params(model) / 1000000) + "M params");
}
extern "C" JNIEXPORT void JNICALL Java_com_oguripet_Llm_unload(JNIEnv*, jobject) {
  if (model) { llama_model_free(model); model = nullptr; }
}
// Empty result means failure (prompt too long or decode error).
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_oguripet_Llm_generate(JNIEnv* e, jobject, jbyteArray in) {
  if (!model) return bytes(e, "");
  std::string s = str(e, in), out;
  const llama_vocab* v = llama_model_get_vocab(model);
  int n = -llama_tokenize(v, s.data(), s.size(), nullptr, 0, true, true);
  if (n <= 0 || n > 2800) return bytes(e, "");
  std::vector<llama_token> t(n);
  llama_tokenize(v, s.data(), s.size(), t.data(), n, true, true);
  auto cp = llama_context_default_params();
  cp.n_ctx = 3072; cp.n_batch = 512; cp.n_threads = 4; cp.n_threads_batch = 4;
  llama_context* c = llama_init_from_model(model, cp);
  if (!c) return bytes(e, "");
  for (int i = 0; i < n; i += 512)
    if (llama_decode(c, llama_batch_get_one(t.data() + i, std::min(512, n - i)))) { llama_free(c); return bytes(e, ""); }
  llama_sampler* sm = llama_sampler_chain_init(llama_sampler_chain_default_params());
  llama_sampler_chain_add(sm, llama_sampler_init_top_k(20));
  llama_sampler_chain_add(sm, llama_sampler_init_top_p(0.8f, 1));
  llama_sampler_chain_add(sm, llama_sampler_init_temp(0.7f));
  llama_sampler_chain_add(sm, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
  for (int i = 0; i < 220; i++) {
    llama_token id = llama_sampler_sample(sm, c, -1);
    if (llama_vocab_is_eog(v, id)) break;
    char b[256]; int l = llama_token_to_piece(v, id, b, sizeof b, 0, false);
    if (l > 0) out.append(b, l);
    if (llama_decode(c, llama_batch_get_one(&id, 1))) break;
  }
  llama_sampler_free(sm); llama_free(c);
  return bytes(e, out);
}
