APP_STL := c++_static
APP_ABI := all

ifeq ($(NATIQ_PREVIEW),1)
APP_CPPFLAGS += -DNATIQ_PREVIEW=1
endif
