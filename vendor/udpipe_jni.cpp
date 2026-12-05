#include "udpipe/udpipe.h"

#include <jni.h>
#include <limits>
#include <memory>

namespace {

using ufal::udpipe::input_format;
using ufal::udpipe::model;
using ufal::udpipe::sentence;

const char* tokenizer_options = "ranges;presegmented";

bool read_bytes(JNIEnv* env, jbyteArray input, std::string& value)
{
  jsize length = env->GetArrayLength(input);
  value.resize(length);
  if (length)
    env->GetByteArrayRegion(input, 0, length, reinterpret_cast<jbyte*>(&value[0]));
  return !env->ExceptionCheck();
}

jobjectArray encode_forms(JNIEnv* env, const std::vector<std::string>& forms)
{
  jclass byte_array_class = env->FindClass("[B");
  if (!byte_array_class)
    return nullptr;
  jobjectArray result = env->NewObjectArray(static_cast<jsize>(forms.size()), byte_array_class, nullptr);
  env->DeleteLocalRef(byte_array_class);
  if (!result)
    return nullptr;
  for (size_t i = 0; i < forms.size(); i++)
  {
    const std::string& form = forms[i];
    if (form.size() > static_cast<size_t>(std::numeric_limits<jsize>::max()))
      return nullptr;
    auto length = static_cast<jsize>(form.size());
    jbyteArray bytes = env->NewByteArray(length);
    if (!bytes)
      return nullptr;
    env->SetByteArrayRegion(bytes, 0, length, reinterpret_cast<const jbyte*>(form.data()));
    if (env->ExceptionCheck())
      return nullptr;
    env->SetObjectArrayElement(result, static_cast<jsize>(i), bytes);
    env->DeleteLocalRef(bytes);
    if (env->ExceptionCheck())
      return nullptr;
  }
  return result;
}

}

extern "C" JNIEXPORT jlong JNICALL
Java_juloo_keyboard2_sentence_CzechTokenizer_openNative(JNIEnv* env, jclass, jbyteArray path)
{
  try
  {
    std::string file_name;
    if (!read_bytes(env, path, file_name))
      return 0;
    std::unique_ptr<model> loaded(model::load(file_name.c_str()));
    if (!loaded)
      return 0;
    std::unique_ptr<input_format> tokenizer(loaded->new_tokenizer(tokenizer_options));
    return tokenizer ? reinterpret_cast<jlong>(loaded.release()) : 0;
  }
  catch (const std::exception&)
  {
    return 0;
  }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_juloo_keyboard2_sentence_CzechTokenizer_tokenizeNative(
    JNIEnv* env, jclass, jlong handle, jbyteArray input, jintArray ranges)
{
  try
  {
    std::string text;
    if (!read_bytes(env, input, text))
      return nullptr;
    const auto* loaded = reinterpret_cast<const model*>(handle);
    std::unique_ptr<input_format> tokenizer(loaded->new_tokenizer(tokenizer_options));
    if (!tokenizer)
      return nullptr;
    tokenizer->set_text(text);

    std::vector<std::string> forms;
    std::vector<jint> offsets;
    size_t max_offsets = env->GetArrayLength(ranges);
    sentence part;
    std::string error;
    while (tokenizer->next_sentence(part, error))
    {
      // Expanded words in a multiword token lack independent editor spans.
      if (!part.multiword_tokens.empty())
        return nullptr;
      for (size_t i = 1; i < part.words.size(); i++)
      {
        size_t start, end;
        if (!part.words[i].get_token_range(start, end)
            || end > max_offsets / 2 || start >= end || offsets.size() + 2 > max_offsets)
          return nullptr;
        forms.push_back(part.words[i].form);
        offsets.push_back(static_cast<jint>(start));
        offsets.push_back(static_cast<jint>(end));
      }
    }
    if (!error.empty())
      return nullptr;
    if (!offsets.empty())
      env->SetIntArrayRegion(ranges, 0, static_cast<jsize>(offsets.size()), offsets.data());
    return env->ExceptionCheck() ? nullptr : encode_forms(env, forms);
  }
  catch (const std::exception&)
  {
    return nullptr;
  }
}

extern "C" JNIEXPORT void JNICALL
Java_juloo_keyboard2_sentence_CzechTokenizer_closeNative(JNIEnv*, jclass, jlong handle)
{
  delete reinterpret_cast<model*>(handle);
}
