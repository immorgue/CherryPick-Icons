package com.cosmod.launcherglass.bridge;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class HookReflection {
  private record Signature(String name, boolean exact, List<Class<?>> arguments) {}
  private static final Map<Class<?>, Map<String, Optional<Field>>> fields = new ConcurrentHashMap<>();
  private static final Map<Class<?>, Map<Signature, Optional<Method>>> methods = new ConcurrentHashMap<>();
  private static final Map<Class<?>, Map<List<Class<?>>, Optional<Constructor<?>>>> constructors =
      new ConcurrentHashMap<>();
  private static final Map<ClassLoader, Set<String>> missingClasses =
      Collections.synchronizedMap(new WeakHashMap<>());
  private static final Map<Object, Map<String, Object>> extra =
      Collections.synchronizedMap(new WeakHashMap<>());

  public static Class<?> findClass(String name, ClassLoader loader) {
    try {
      return Class.forName(name, false, loader);
    } catch (ClassNotFoundException e) {
      throw new IllegalArgumentException(name, e);
    }
  }

  public static Class<?> findClassIfExists(String name, ClassLoader loader) {
    Set<String> missing = missingClasses.computeIfAbsent(loader, key -> ConcurrentHashMap.newKeySet());
    if (missing.contains(name)) return null;
    try {
      return Class.forName(name, false, loader);
    } catch (ClassNotFoundException e) {
      missing.add(name);
      return null;
    } catch (LinkageError e) {
      return null;
    }
  }

  public static Field findField(Class<?> type, String name) {
    Field field = findFieldIfExists(type, name);
    if (field != null) return field;
    throw new IllegalArgumentException("Field " + type.getName() + "." + name);
  }

  private static Optional<Field> lookupField(Class<?> type, String name) {
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      try {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return Optional.of(f);
      } catch (NoSuchFieldException ignored) {
      }
    return Optional.empty();
  }

  public static Field findFieldIfExists(Class<?> type, String name) {
    return fields.computeIfAbsent(type, k -> new ConcurrentHashMap<>())
        .computeIfAbsent(name, k -> lookupField(type, k)).orElse(null);
  }

  public static Object getObjectField(Object o, String n) {
    try {
      return findField(o.getClass(), n).get(o);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  public static Object getStaticObjectField(Class<?> c, String n) {
    try {
      return findField(c, n).get(null);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  public static int getIntField(Object o, String n) {
    return ((Number) getObjectField(o, n)).intValue();
  }

  public static float getFloatField(Object o, String n) {
    return ((Number) getObjectField(o, n)).floatValue();
  }

  public static boolean getBooleanField(Object o, String n) {
    return (Boolean) getObjectField(o, n);
  }

  public static int getStaticIntField(Class<?> c, String n) {
    return ((Number) getStaticObjectField(c, n)).intValue();
  }

  public static void setObjectField(Object o, String n, Object v) {
    try {
      findField(o.getClass(), n).set(o, v);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  public static void setIntField(Object o, String n, int v) {
    setObjectField(o, n, v);
  }

  public static void setFloatField(Object o, String n, float v) {
    setObjectField(o, n, v);
  }

  public static void setBooleanField(Object o, String n, boolean v) {
    setObjectField(o, n, v);
  }

  public static Object getAdditionalInstanceField(Object o, String n) {
    synchronized (extra) {
      Map<String, Object> m = extra.get(o);
      return m == null ? null : m.get(n);
    }
  }

  public static Object setAdditionalInstanceField(Object o, String n, Object v) {
    synchronized (extra) {
      return extra.computeIfAbsent(o, k -> new HashMap<>()).put(n, v);
    }
  }

  public static Method findMethodExact(Class<?> c, String n, Class<?>... types) {
    Signature key = new Signature(n, true, Arrays.asList(types.clone()));
    return methods.computeIfAbsent(c, k -> new ConcurrentHashMap<>())
        .computeIfAbsent(key, k -> lookupExact(c, n, types))
        .orElseThrow(() -> new IllegalArgumentException(n + Arrays.toString(types)));
  }

  private static Optional<Method> lookupExact(Class<?> c, String n, Class<?>[] types) {
    try {
      Method m = c.getDeclaredMethod(n, types);
      m.setAccessible(true);
      return Optional.of(m);
    } catch (NoSuchMethodException e) {
      return Optional.empty();
    }
  }

  private static Class<?> box(Class<?> c) {
    if (!c.isPrimitive()) return c;
    if (c == int.class) return Integer.class;
    if (c == boolean.class) return Boolean.class;
    if (c == float.class) return Float.class;
    if (c == double.class) return Double.class;
    if (c == long.class) return Long.class;
    if (c == short.class) return Short.class;
    if (c == byte.class) return Byte.class;
    if (c == char.class) return Character.class;
    return c;
  }

  private static int score(Class<?>[] parameters, Class<?>[] args) {
    if (parameters.length != args.length) return -1;
    int score = 0;
    for (int i = 0; i < args.length; i++) {
      Class<?> p = box(parameters[i]), a = args[i] == null ? null : box(args[i]);
      if (a == null) {
        if (parameters[i].isPrimitive()) return -1;
        score += 10;
      } else if (p == a) {
      } else if (p.isAssignableFrom(a)) {
        score += 2;
        Class<?> k = a;
        while (k != null && k != p) {
          score++;
          k = k.getSuperclass();
        }
      } else if (parameters[i].isPrimitive() && widening(a, p) >= 0) {
        score += 8 + widening(a, p);
      } else return -1;
    }
    return score;
  }

  private static int widening(Class<?> from, Class<?> to) {
    Class<?>[] path;
    if (from == Byte.class)
      path = new Class[] {Short.class, Integer.class, Long.class, Float.class, Double.class};
    else if (from == Short.class || from == Character.class)
      path = new Class[] {Integer.class, Long.class, Float.class, Double.class};
    else if (from == Integer.class) path = new Class[] {Long.class, Float.class, Double.class};
    else if (from == Long.class) path = new Class[] {Float.class, Double.class};
    else if (from == Float.class) path = new Class[] {Double.class};
    else return -1;
    for (int i = 0; i < path.length; i++) if (path[i] == to) return i;
    return -1;
  }

  private static boolean moreSpecific(Class<?>[] left, Class<?>[] right) {
    boolean narrower = false;
    for (int i = 0; i < left.length; i++) {
      if (left[i] == right[i]) continue;
      if (!box(right[i]).isAssignableFrom(box(left[i]))) return false;
      narrower = true;
    }
    return narrower;
  }

  // callMethod runs many times a frame from the draw and pre-draw hooks. The map path
  // below allocates a Signature, a cloned argument array, a list and capturing lambdas on
  // every call, and a cached miss built a fresh IllegalArgumentException (message plus a
  // full stack walk) each time, which the callers catch and drop: several draw paths probe
  // a method the ColorOS class does not have. simpleperf on the launcher's main thread put
  // Throwable.fillInStackTrace at ~15%. A hit is now a ClassValue read and an identity scan
  // of a small copy-on-write array; a known miss throws one shared stackless exception.
  private static final class BestMatch {
    final String name;
    final Class<?>[] args;
    final Method method; // null = no such method
    BestMatch(String name, Class<?>[] args, Method method) {
      this.name = name;
      this.args = args;
      this.method = method;
    }
  }

  private static final class BestMatches {
    volatile BestMatch[] entries = new BestMatch[0];
  }

  private static final ClassValue<BestMatches> bestMatches = new ClassValue<>() {
    @Override
    protected BestMatches computeValue(Class<?> type) {
      return new BestMatches();
    }
  };

  private static final IllegalArgumentException MISSING_METHOD =
      new IllegalArgumentException("Method not found (cached miss)") {
        @Override
        public synchronized Throwable fillInStackTrace() {
          return this;
        }
      };

  public static Method findMethodBestMatch(Class<?> type, String name, Class<?>... args) {
    BestMatches table = bestMatches.get(type);
    outer:
    for (BestMatch e : table.entries) {
      if (!e.name.equals(name) || e.args.length != args.length) continue;
      for (int i = 0; i < args.length; i++) if (e.args[i] != args[i]) continue outer;
      if (e.method == null) throw MISSING_METHOD;
      return e.method;
    }
    Method found = lookupBest(type, name, args).orElse(null);
    synchronized (table) {
      BestMatch[] old = table.entries;
      if (old.length < 64) {
        BestMatch[] next = Arrays.copyOf(old, old.length + 1);
        next[old.length] = new BestMatch(name, args.clone(), found);
        table.entries = next;
      }
    }
    if (found == null)
      throw new IllegalArgumentException(
          "Method " + type.getName() + "." + name + Arrays.toString(args));
    return found;
  }

  private static Optional<Method> lookupBest(Class<?> type, String name, Class<?>[] args) {
    Method best = null;
    int min = Integer.MAX_VALUE;
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      for (Method m : c.getDeclaredMethods()) {
        if (!m.getName().equals(name)) continue;
        int s = score(m.getParameterTypes(), args);
        if (s >= 0
            && (s < min
                || (s == min
                    && best != null
                    && moreSpecific(m.getParameterTypes(), best.getParameterTypes())))) {
          best = m;
          min = s;
        }
      }
    if (best == null) return Optional.empty();
    best.setAccessible(true);
    return Optional.of(best);
  }

  private static Class<?>[] types(Object[] args) {
    Class<?>[] out = new Class<?>[args.length];
    for (int i = 0; i < args.length; i++) out[i] = args[i] == null ? null : args[i].getClass();
    return out;
  }

  private static Object invoke(Method m, Object o, Object[] args) {
    try {
      return m.invoke(o, args);
    } catch (InvocationTargetException e) {
      throw new IllegalStateException(e.getCause());
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  public static Object callMethod(Object o, String n, Object... args) {
    return invoke(findMethodBestMatch(o.getClass(), n, types(args)), o, args);
  }

  public static Object callStaticMethod(Class<?> c, String n, Object... args) {
    return invoke(findMethodBestMatch(c, n, types(args)), null, args);
  }

  public static Object newInstance(Class<?> c, Object... args) {
    Class<?>[] types = types(args);
    Constructor<?> ctor = constructors.computeIfAbsent(c, k -> new ConcurrentHashMap<>())
        .computeIfAbsent(Arrays.asList(types), k -> lookupConstructor(c, types))
        .orElseThrow(() -> new IllegalArgumentException("Constructor " + c.getName()));
    try {
      return ctor.newInstance(args);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Optional<Constructor<?>> lookupConstructor(Class<?> c, Class<?>[] types) {
    Constructor<?> best = null;
    int min = Integer.MAX_VALUE;
    for (Constructor<?> k : c.getDeclaredConstructors()) {
      int s = score(k.getParameterTypes(), types);
      if (s >= 0 && s < min) {
        best = k;
        min = s;
      }
    }
    if (best == null) return Optional.empty();
    best.setAccessible(true);
    return Optional.of(best);
  }

  public static HookCallback.Unhook findAndHookMethod(Class<?> c, String name, Object... params) {
    Class<?>[] types = new Class<?>[params.length - 1];
    for (int i = 0; i < types.length; i++)
      types[i] =
          params[i] instanceof Class
              ? (Class<?>) params[i]
              : findClass((String) params[i], c.getClassLoader());
    return HookRuntime.hookMethod(
        findMethodExact(c, name, types), (HookCallback) params[params.length - 1]);
  }

  public static HookCallback.Unhook findAndHookMethod(
      String name, ClassLoader loader, String method, Object... params) {
    return findAndHookMethod(findClass(name, loader), method, params);
  }
}
